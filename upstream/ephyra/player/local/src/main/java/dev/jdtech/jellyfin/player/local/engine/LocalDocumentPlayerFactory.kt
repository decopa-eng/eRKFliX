package dev.jdtech.jellyfin.player.local.engine

import androidx.media3.common.C
import androidx.media3.common.Player
import dev.jdtech.jellyfin.domain.playback.model.PlayerEngineId
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient

/** Reuse the native engine without the Jellyfin network client or credentials. */
class LocalDocumentPlayerFactory @Inject constructor(
    private val engines: Map<PlayerEngineId, @JvmSuppressWildcards PlayerEngine>,
) {
    fun create(scope: CoroutineScope): Player {
        // A local preview does not follow HTTP media references or carry server credentials.
        val client = OkHttpClient.Builder().addInterceptor {
            throw IOException("Network media is disabled in local document preview")
        }.build()
        return engines.getValue(PlayerEngineId.EXOPLAYER).create(
            PlayerEngineConfig(
                httpClient = client,
                subtitleDelayUs = { 0L },
                itemDurationUs = { C.TIME_UNSET },
                subtitleDelayUsFor = { 0L },
                scope = scope,
            ),
        ).player
    }
}
