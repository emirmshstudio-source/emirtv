package com.example.emirtv.parental

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

enum class AdultPinMode { SETUP, UNLOCK, VERIFY_OLD, CHANGE }
data class AdultAccessState(
    val unlocked: Boolean = false, val hasPin: Boolean = false, val busy: Boolean = false,
    val mode: AdultPinMode? = null, val error: String? = null, val unavailable: Boolean = false,
    val errorRevision: Int = 0,
)

class IptvAdultAccess(private val store: AdultPinStore = MemoryAdultPinStore(), private val nowNanos: () -> Long = System::nanoTime) {
    private var record: AdultPinRecord? = null
    private val _state = MutableStateFlow(AdultAccessState())
    val state = _state.asStateFlow()
    val visibility = state.map { it.unlocked }.distinctUntilChanged()
    val unlocked get() = state.value.unlocked
    private val epoch = AtomicLong()
    private val verification = Mutex()
    private var failures = 0
    private var nextAttemptAt = 0L
    init {
        try { record = store.read(); _state.value = AdultAccessState(hasPin = record != null) }
        catch (_: Exception) { _state.value = AdultAccessState(unavailable=true, error=AppStrings.get(R.string.adult_err_read_pin)) }
    }
    fun requestToggle() {
        if (_state.value.busy || _state.value.unavailable) return
        if (unlocked) lock() else _state.update { it.copy(mode=if (record == null) AdultPinMode.SETUP else AdultPinMode.UNLOCK, error=null) }
    }
    fun requestChange() {
        if (_state.value.busy || _state.value.unavailable || record == null) return
        _state.update { it.copy(mode=AdultPinMode.VERIFY_OLD, error=null) }
    }
    fun dismiss() { epoch.incrementAndGet(); _state.update { it.copy(mode=null, error=null) } }
    fun lock() { epoch.incrementAndGet(); _state.update { it.copy(unlocked=false, mode=null, error=null) } }

    suspend fun submit(pin: String, confirmation: String = "") = verification.withLock {
        val mode = _state.value.mode ?: return@withLock
        if (_state.value.unavailable) return@withLock
        if (pin.length != 4 || pin.any { it !in '0'..'9' }) {
            _state.update { it.copy(error=AppStrings.get(R.string.adult_err_pin_format)) }; return@withLock
        }
        if ((mode == AdultPinMode.SETUP || mode == AdultPinMode.CHANGE) && pin != confirmation) {
            _state.update { it.copy(error=AppStrings.get(R.string.adult_err_pin_mismatch)) }; return@withLock
        }
        val remainingNanos = nextAttemptAt - nowNanos()
        if (remainingNanos > 0L) {
            val remainingSec = ((remainingNanos + 999_999_999L) / 1_000_000_000L).coerceAtLeast(1L)
            _state.update {
                it.copy(
                    error = AppStrings.get(R.string.adult_err_too_many_attempts, remainingSec),
                    errorRevision = it.errorRevision + 1,
                )
            }
            return@withLock
        }
        val owner = epoch.get()
        _state.update { it.copy(busy=true, error=null) }
        try {
            if (mode == AdultPinMode.SETUP || mode == AdultPinMode.CHANGE) {
                val next = withContext(Dispatchers.Default) { AdultPinRecord.create(pin) }
                if (owner != epoch.get()) return@withLock
                withContext(Dispatchers.IO) { store.write(next) }
                record = next
                _state.update { it.copy(hasPin=true,
                    unlocked=if (owner == epoch.get()) mode == AdultPinMode.SETUP || it.unlocked else false,
                    mode=if (owner == epoch.get()) null else it.mode) }
            } else {
                val valid = withContext(Dispatchers.Default) { record?.matches(pin) == true }
                if (owner != epoch.get()) return@withLock
                if (valid) {
                    failures = 0
                    _state.update { it.copy(unlocked=mode == AdultPinMode.UNLOCK || it.unlocked,
                        mode=if (mode == AdultPinMode.VERIFY_OLD) AdultPinMode.CHANGE else null) }
                } else {
                    failures++
                    val errorMsg = if (failures >= 5) {
                        nextAttemptAt = nowNanos() + 30_000_000_000L
                        failures = 0
                        AppStrings.get(R.string.adult_err_too_many_attempts, 30L)
                    } else {
                        AppStrings.get(R.string.adult_err_wrong_pin)
                    }
                    _state.update { it.copy(error = errorMsg, errorRevision = it.errorRevision + 1) }
                }
            }
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(unlocked=false) }
            throw cancelled
        } catch (_: Exception) {
            _state.update { it.copy(error=AppStrings.get(R.string.adult_err_operation_failed), unlocked=false) }
        } finally { _state.update { it.copy(busy=false) } }
    }
}
