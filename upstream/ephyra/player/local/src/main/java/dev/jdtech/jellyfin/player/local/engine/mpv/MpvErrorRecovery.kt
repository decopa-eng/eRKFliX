package dev.jdtech.jellyfin.player.local.engine.mpv

import androidx.media3.common.PlaybackException
import dev.jdtech.mpv.MPVLib.MpvError
import dev.jdtech.mpv.MPVLib.MpvLogLevel

/**
 * CE (#474): what [MPVPlayer.prepare] does after a playback error, and how a load that fails then
 * is reported.
 *
 * After an error, prepare() loads the item the error was on again, at the position it broke (as
 * ExoPlayer does), instead of loading the whole playlist from its first start position. Only until
 * the playlist is replaced: setMediaItems followed by prepare() is a new load, as before.
 *
 * A load that fails while reloading after a network error is reported as a network error, so the
 * player keeps waiting for the network ([dev.jdtech.jellyfin.player.local.domain.NetworkRecovery])
 * instead of giving up at the first failed retry, unless a definite HTTP or format error is known.
 *
 * CE (#576): so is a first load that fails because the server could not be reached (the next
 * episode of a queue while the network is down), as ExoPlayer reports it: the player waits for the
 * network there too. Any other failed load keeps its plain error (#446).
 *
 * Not thread-safe: [MPVPlayer] calls it on the main thread.
 */
internal class MpvErrorRecovery {

    /** The item the current error is on, until prepare() or a new playlist. */
    private var failedIndex: Int? = null

    /** The current error is a network error. */
    private var networkError = false

    /** The load in progress is a reload after a network error. */
    private var reloadingAfterNetworkError = false

    /** The player reported an error with [errorCode] on the item at [index]. */
    fun onError(index: Int, errorCode: Int) {
        failedIndex = index
        networkError = errorCode in NETWORK_ERRORS
    }

    /** The playlist was replaced, or another item was picked: the next prepare() is a new load. */
    fun forget() {
        failedIndex = null
        networkError = false
        reloadingAfterNetworkError = false
    }

    /**
     * prepare() was called on a playlist of [itemCount] items. Returns the index of the item to
     * load again after an error, or null for a normal prepare.
     */
    fun onPrepare(itemCount: Int): Int? {
        val index = failedIndex?.takeIf { it in 0 until itemCount }
        reloadingAfterNetworkError = index != null && networkError
        failedIndex = null
        networkError = false
        return index
    }

    /** The file mpv was loading opened. */
    fun fileLoaded() {
        reloadingAfterNetworkError = false
    }

    /**
     * The error code for a file that failed to open. [message] is the last error mpv logged for it
     * and [errors] all of them, oldest first. [mpvError] is mpv's error code for the end, if any:
     * the lines decide first, since mpv reports a refused connection as a plain loading failure.
     */
    fun loadErrorCode(
        message: String?,
        errors: List<String> = listOfNotNull(message),
        mpvError: Int? = null,
    ): Int =
        when {
            // A server's explicit HTTP rejection is not loss of connectivity. Even if the
            // previous attempt failed on the network, stop automatic recovery at this answer.
            (errors + listOfNotNull(message)).any(::isHttpError) ->
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            errors.any(::isConnectionError) ->
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            message?.contains("recognize file format") == true ->
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
            mpvError == MpvError.MPV_ERROR_UNKNOWN_FORMAT ->
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
            reloadingAfterNetworkError ->
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        }

    companion object {
        private val NETWORK_ERRORS =
            setOf(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            )

        private val HTTP_CONNECTION_ERROR_REASONS =
            listOf(
                "Connection reset",
                "timed out",
                "Connection refused",
                "Network is unreachable",
                "No route to host",
                "Host is unreachable",
                "Broken pipe",
                "Software caused connection abort",
                "End of file",
                "I/O error",
                "Input/output error",
            )

        /**
         * #576: ffmpeg's TCP layer could not connect: "ffmpeg: tcp: Connection to tcp://host:8096
         * failed: Connection refused" with the server gone, "... failed: Network is unreachable"
         * without a network, and its lines for a timeout or a host name that does not resolve.
         *
         * #996: ffmpeg's HTTP/HTTPS layer also loses the connection after TCP connected (e.g.
         * "ffmpeg: http: Error reading HTTP response: Connection reset by peer" or a timeout). An
         * HTTP status answer from the server ("ffmpeg: http: HTTP error 404 Not Found") is no
         * connection error, as ExoPlayer's bad HTTP status is none.
         */
        private fun httpBody(error: String): String? =
            when {
                error.startsWith("ffmpeg: http:") -> error.removePrefix("ffmpeg: http:")
                error.startsWith("ffmpeg: https:") -> error.removePrefix("ffmpeg: https:")
                else -> null
            }?.trimStart()

        fun isHttpError(error: String): Boolean =
            httpBody(error)?.startsWith("HTTP error") == true

        // FFmpeg 9.1 reports HTTP 403 at WARN on actual Android; do not discard it
        // before the load/stream classifiers see it. Other warnings stay diagnostic-only.
        private val HTTP_STATUS_WARNING = Regex("^HTTP error [45][0-9]{2}(?:\\s|$)")

        fun shouldCollectFailureLog(prefix: String, level: Int, text: String): Boolean =
            level <= MpvLogLevel.MPV_LOG_LEVEL_ERROR ||
                (level == MpvLogLevel.MPV_LOG_LEVEL_WARN &&
                    httpBody("$prefix: ${text.trim()}")?.let {
                        HTTP_STATUS_WARNING.containsMatchIn(it)
                    } == true)

        fun isConnectionError(error: String): Boolean {
            if (error.startsWith("ffmpeg: tcp:")) return true
            val httpBody = httpBody(error) ?: return false
            if (httpBody.startsWith("HTTP error")) return false
            return HTTP_CONNECTION_ERROR_REASONS.any { httpBody.contains(it, ignoreCase = true) }
        }
    }
}
