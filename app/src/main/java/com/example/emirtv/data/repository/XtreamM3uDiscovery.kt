package com.example.emirtv.data.repository

import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.data.remote.XtreamCodesClient
import com.example.emirtv.data.remote.XtreamM3uAddress
import com.example.emirtv.model.Channel
import com.example.emirtv.parental.AdultCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class DiscoveredXtreamPlaylist(val playlist: PlaylistEntity, val channels: List<Channel>)

internal class XtreamM3uDiscovery(
    private val authenticate: suspend (XtreamM3uAddress) -> Boolean = { address ->
        XtreamCodesClient.authenticate(address.serverUrl, address.username, address.password,
            callTimeoutMs = 5_000).getOrNull()?.isAuthorized == true
    },
    private val categories: suspend (XtreamM3uAddress) -> Map<String, String> = { address ->
        XtreamCodesClient.getLiveCategories(address.serverUrl, address.username, address.password)
    },
    private val streams: suspend (XtreamM3uAddress, Map<String, String>) -> List<Channel> = { address, groups ->
        XtreamCodesClient.getLiveStreams(address.serverUrl, address.username, address.password, groups)
    },
) {
    suspend fun discover(playlist: PlaylistEntity, progress: ((String, String?) -> Unit)?): DiscoveredXtreamPlaylist? {
        if (!playlist.type.equals("M3U", true)) return null
        val address = XtreamM3uAddress.parse(playlist.url) ?: return null
        progress?.invoke(
            AppStrings.get(R.string.importer_checking_source_type),
            AppStrings.get(R.string.importer_verifying_xtream),
        )
        return try {
            val authorized = authenticate(address)
            currentCoroutineContext().ensureActive()
            if (!authorized) return null
            progress?.invoke(
                AppStrings.get(R.string.importer_loading_with_xtream),
                AppStrings.get(R.string.importer_fetching_live_categories),
            )
            val groups = categories(address)
            currentCoroutineContext().ensureActive()
            if (groups.isEmpty()) return null
            val channels = streams(address, groups)
            currentCoroutineContext().ensureActive()
            if (channels.isEmpty()) return null
            DiscoveredXtreamPlaylist(
                playlist.copy(type = "XTREAM", url = null, serverUrl = address.serverUrl,
                    username = address.username, password = address.password,
                    epgUrl = playlist.epgUrl ?: XtreamCodesClient.getEpgUrl(address.serverUrl, address.username, address.password)),
                withContext(Dispatchers.Default) {
                    channels.map { it.copy(isIptvAdult = AdultCategory.matches(it.category)) }
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Detection is optional; the original M3U import remains the fallback.
            null
        }
    }
}
