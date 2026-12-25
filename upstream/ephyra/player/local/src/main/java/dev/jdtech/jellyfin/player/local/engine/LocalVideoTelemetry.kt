package dev.jdtech.jellyfin.player.local.engine

import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import timber.log.Timber

/** One observation per ExoPlayer. No polling, media identifier, URI or exception text. */
@UnstableApi
internal class LocalVideoTelemetry : AnalyticsListener {
    private val timing = LocalBufferObservation()
    private var decoder: String? = null
    private var initialized = 0L
    private var released = false

    override fun onVideoEnabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
        decoder = null
        initialized = 0
    }

    override fun onVideoDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        decoder = safeDecoderName(decoderName)
        initialized = (initialized + 1).coerceAtMost(Int.MAX_VALUE.toLong())
        if (!released) Timber.tag("eRKVISION.VideoEvidence").i("decoder_initialized name=%s", decoder ?: "unknown")
    }

    // These are separate callback observations, not a claim that a frame of
    // this exact size reached a physical display. No source metadata used.
    override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        if (!released) Timber.tag("eRKVISION.VideoEvidence").i(
            "decoder_input size=%s", videoDimensionsEvidence(format.width, format.height) ?: "unknown")
    }

    override fun onVideoSizeChanged(eventTime: AnalyticsListener.EventTime, videoSize: VideoSize) {
        if (!released) Timber.tag("eRKVISION.VideoEvidence").i(
            "reported_video_size size=%s", videoDimensionsEvidence(videoSize.width, videoSize.height) ?: "unknown")
    }

    override fun onVideoDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
        // Renderer counters may include seeks, flushes and more than one decoder.
        // Never report these as a physical output frame-loss measurement.
        decoderCounters.ensureUpdated()
        val counts = LocalRendererCounts.from(
            decoderCounters.renderedOutputBufferCount,
            decoderCounters.droppedBufferCount,
            decoderCounters.skippedOutputBufferCount,
            decoderCounters.maxConsecutiveDroppedBufferCount,
        )
        Timber.tag("eRKVISION.Video").i(
            "renderer_end decoder=%s decoder_initializations=%s rendered_buffers=%s dropped_buffers=%s skipped_output_buffers=%s max_consecutive_dropped=%s",
            decoder ?: "unknown", initialized, counts?.rendered ?: "unknown",
            counts?.dropped ?: "unknown", counts?.skipped ?: "unknown", counts?.maxConsecutiveDropped ?: "unknown",
        )
        decoder = null
        initialized = 0
    }

    override fun onEvents(player: Player, events: AnalyticsListener.Events) {
        if (released) return
        timing.observe(
            SystemClock.elapsedRealtime(),
            player.playbackState == Player.STATE_BUFFERING &&
                player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE,
        )
    }

    override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
        if (!released) {
            timing.firstFrame(SystemClock.elapsedRealtime())
            Timber.tag("eRKVISION.VideoEvidence").i("first_frame_observed")
        }
    }

    override fun onPlayerReleased(eventTime: AnalyticsListener.EventTime) {
        if (released) return
        released = true
        val result = timing.finish(SystemClock.elapsedRealtime())
        Timber.tag("eRKVISION.Video").i(
            "session_end first_observed_buffer_to_frame_ms=%s post_frame_buffer_events=%s post_frame_buffer_ms=%s",
            result.firstObservedBufferToFrameMs ?: "unknown",
            result.postFrameBufferEvents ?: "unknown", result.postFrameBufferMs ?: "unknown",
        )
    }
}

/** Unknown or malformed geometry must not appear as a known decoded size. */
internal fun videoDimensionsEvidence(width: Int, height: Int): String? =
    if (width in 1..32768 && height in 1..32768) "${width}x${height}" else null

internal fun safeDecoderName(value: String): String? =
    value.takeIf { it.length in 1..128 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "._-" } }

internal data class LocalRendererCounts(val rendered: Int, val dropped: Int, val skipped: Int, val maxConsecutiveDropped: Int) {
    companion object {
        fun from(rendered: Int, dropped: Int, skipped: Int, max: Int): LocalRendererCounts? =
            if (rendered >= 0 && dropped >= 0 && skipped >= 0 && max in 0..dropped)
                LocalRendererCounts(rendered, dropped, skipped, max) else null
    }
}

internal data class LocalBufferSnapshot(
    val firstObservedBufferToFrameMs: Long?,
    val postFrameBufferEvents: Long?,
    val postFrameBufferMs: Long?,
)

/**
 * Callback-observed elapsed time, not precise decoder startup or network stall
 * time. Counts post-first-frame buffering while play is requested and not
 * suppressed, including seeks. Paused buffering is excluded.
 */
internal class LocalBufferObservation {
    private var last = -1L
    private var valid = true
    private var firstBuffer: Long? = null
    private var frame: Long? = null
    private var active: Long? = null
    private var lastBuffering = false
    private var postFrameArmed = false
    private var count = 0L
    private var total = 0L
    private var finished: LocalBufferSnapshot? = null

    private fun accept(now: Long): Boolean {
        if (finished != null || !valid) return false
        if (now < 0 || now < last) {
            valid = false
            return false
        }
        last = now
        return true
    }

    fun observe(now: Long, isBuffering: Boolean) {
        if (!accept(now)) return
        if (frame == null && isBuffering && firstBuffer == null) firstBuffer = now
        if (frame != null) {
            if (!isBuffering) {
                postFrameArmed = true
                closeInterval(now)
            } else if (postFrameArmed && active == null) {
                count++
                active = now
            }
        }
        lastBuffering = isBuffering
    }

    fun firstFrame(now: Long) {
        if (!accept(now) || frame != null) return
        frame = now
        // A first-frame callback can precede the READY callback in the same
        // queue. Do not count that startup state as a post-frame stall.
        postFrameArmed = !lastBuffering
    }

    private fun closeInterval(now: Long) {
        active?.let { total += now - it }
        active = null
    }

    fun finish(now: Long): LocalBufferSnapshot {
        finished?.let { return it }
        if (accept(now)) closeInterval(now)
        val result = if (!valid || frame == null) LocalBufferSnapshot(null, null, null)
        else LocalBufferSnapshot(firstBuffer?.let { frame!! - it },
            count.takeIf { postFrameArmed }, total.takeIf { postFrameArmed })
        finished = result
        return result
    }
}
