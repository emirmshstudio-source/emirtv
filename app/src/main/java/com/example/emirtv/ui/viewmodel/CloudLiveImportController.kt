package com.example.emirtv.ui.viewmodel

import com.example.emirtv.R
import com.example.emirtv.data.repository.ChannelRepository
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.*
import com.example.emirtv.plugin.model.CloudMediaRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CloudLiveImportStatus(val busy: Boolean = false, val message: String? = null)

internal class CloudLiveImportController(
    private val scope: CoroutineScope,
    private val repository: ChannelRepository,
    private val provider: (String) -> CloudStreamPluginAdapter? = { PluginManager.getProvider(it) as? CloudStreamPluginAdapter },
    private val currentMode: (CloudLiveCategory) -> CloudLiveImportMode = CloudLiveImportSettings::mode,
    private val saveMode: (CloudLiveCategory, CloudLiveImportMode) -> Unit = CloudLiveImportSettings::save,
) {
    private val _status = MutableStateFlow<Map<String, CloudLiveImportStatus>>(emptyMap())
    val status = _status.asStateFlow()

    fun save(row: CloudMediaRow, mode: CloudLiveImportMode) {
        val category = CloudLiveCategory.from(row) ?: return
        // One import at a time also prevents simultaneous overrides from losing each other.
        if (_status.value.values.any { it.busy }) return
        _status.value = _status.value + (category.key to CloudLiveImportStatus(busy = true))
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val adapter = provider(category.providerId) ?: error(AppStrings.get(R.string.vm_live_import_plugin_uninstalled))
                    val channels = repository.loadCloudLiveChannels(adapter, mapOf(category.key to mode))
                    val previous = currentMode(category)
                    saveMode(category, mode)
                    val applied = try {
                        repository.applyCloudLiveImport(adapter.id, adapter.name, channels)
                    } catch (failure: Exception) {
                        saveMode(category, previous)
                        throw failure
                    }
                    val count = channels.count { it.category == category.title }
                    if (applied) AppStrings.get(R.string.vm_live_import_saved_applied, count)
                    else AppStrings.get(R.string.vm_live_import_saved_select, count, adapter.name)
                }
                _status.value = _status.value + (category.key to CloudLiveImportStatus(message = result))
            } catch (cancelled: CancellationException) {
                _status.value = _status.value + (category.key to CloudLiveImportStatus())
                throw cancelled
            } catch (error: Exception) {
                _status.value = _status.value + (category.key to CloudLiveImportStatus(
                    message = AppStrings.get(R.string.vm_live_import_failed, error.localizedMessage.orEmpty())))
            }
        }
    }
}
