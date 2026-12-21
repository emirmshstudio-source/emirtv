package com.example.emirtv.plugin

import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** Optional host protocol, using only framework types shared with a plugin's class loader. */
internal object PluginSettingsBridge {
    const val SERVICE = "com.example.emirtv.plugin.settings.apply"
    const val APPLIED = 1
    const val EMPTY_CONFIRMED = "empty_confirmed"
    data class Change(val providerId: String, val emptyConfirmed: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val changes = MutableSharedFlow<Change>()
    val applied = changes.asSharedFlow()

    fun context(base: Context, providerId: String, invalidate: () -> Unit): Context {
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (resultCode != APPLIED) return
                invalidate()
                scope.launch {
                    changes.emit(Change(providerId, resultData?.getBoolean(EMPTY_CONFIRMED) == true))
                }
            }
        }
        return object : ContextWrapper(base) {
            override fun getSystemService(name: String): Any? =
                if (name == SERVICE) receiver else super.getSystemService(name)
        }
    }
}
