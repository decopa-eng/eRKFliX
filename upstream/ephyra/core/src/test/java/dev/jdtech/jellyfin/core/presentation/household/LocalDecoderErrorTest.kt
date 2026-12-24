package dev.jdtech.jellyfin.core.presentation.household

import androidx.media3.common.PlaybackException
import dev.jdtech.jellyfin.core.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalDecoderErrorTest {
    @Test
    fun capabilityAndUnsupportedCodesHaveSpecificExplanation() {
        for (code in listOf(PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)) {
            assertEquals(R.string.erk_local_decoder_capability, localDecoderErrorLabel(code))
        }
    }

    @Test
    fun decoderExecutionFailureDoesNotClaimUnsupportedFormat() {
        for (code in listOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED)) {
            assertEquals(R.string.erk_local_decoder_failure, localDecoderErrorLabel(code))
        }
    }

    @Test
    fun unrelatedOrUnknownErrorsRetainExistingGenericExplanation() {
        for (code in listOf(null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION, PlaybackException.ERROR_CODE_UNSPECIFIED)) {
            assertNull(localDecoderErrorLabel(code))
        }
    }
}
