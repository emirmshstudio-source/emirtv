package com.example.emirtv.plugin

import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamSource

/** Optional capability: enumerate links without selecting or starting a stream. */
interface StreamSourceScanner {
    suspend fun scanSources(channel: Channel, onSource: (StreamSource) -> Unit)
}

fun sourceScannerFor(channel: Channel?): StreamSourceScanner? {
    val reference = channel?.resolverUrl ?: channel?.streamUrl ?: return null
    val providerId = when {
        reference.startsWith("cs3://", true) -> reference.substringAfter("://").substringBefore('?')
        reference.startsWith("plugin://", true) -> reference.substringAfter("://").substringBefore('/')
        else -> return null
    }
    return PluginManager.getProvider(providerId) as? StreamSourceScanner
}
