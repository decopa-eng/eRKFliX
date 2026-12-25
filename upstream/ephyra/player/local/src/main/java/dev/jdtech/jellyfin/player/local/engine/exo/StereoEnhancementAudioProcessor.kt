package dev.jdtech.jellyfin.player.local.engine.exo

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Session-fixed adapter for explicitly admitted decoded stereo PCM16.
 * Registered only for an explicit PCM session choice, never the default path. A new processor
 * must be constructed for policy or mode changes; an encoded output request
 * must never install an active processor.
 */
@UnstableApi
internal class StereoEnhancementAudioProcessor(
    private val requested: StereoEnhancement,
    private val originalBitstreamRequested: Boolean,
) : BaseAudioProcessor() {
    private var dsp: StereoPcmEnhancement? = null
    private val scratch = ShortArray(2048)
    @Volatile var processedSinceFlush = false
        private set

    private fun mode(format: AudioProcessor.AudioFormat): StereoEnhancement =
        admittedStereoEnhancement(requested,
            format.encoding == C.ENCODING_PCM_16BIT && format.sampleRate in 8000..192000,
            format.channelCount, originalBitstreamRequested)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (mode(inputAudioFormat) == StereoEnhancement.OFF) AudioProcessor.AudioFormat.NOT_SET
        else inputAudioFormat

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        processedSinceFlush = false
        dsp = if (mode(inputAudioFormat) == StereoEnhancement.OFF) null
        else StereoPcmEnhancement(inputAudioFormat.sampleRate)
    }

    override fun onReset() { dsp = null; processedSinceFlush = false }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val processor = checkNotNull(dsp) { "Inactive stereo enhancement" }
        val active = mode(inputAudioFormat)
        check(active != StereoEnhancement.OFF)
        val bytes = inputBuffer.remaining()
        require(bytes % 4 == 0 && inputBuffer.order() == ByteOrder.nativeOrder())
        if (bytes == 0) return
        val output = replaceOutputBuffer(bytes)
        while (inputBuffer.hasRemaining()) {
            val count = minOf(scratch.size, inputBuffer.remaining() / 2)
            for (i in 0 until count) scratch[i] = inputBuffer.short
            processor.process(scratch, 0, count, active)
            for (i in 0 until count) output.putShort(scratch[i])
        }
        output.flip()
        processedSinceFlush = true
    }
}
