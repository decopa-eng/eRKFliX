package dev.jdtech.jellyfin.core.presentation.household

import androidx.media3.common.PlaybackException
import dev.jdtech.jellyfin.core.R

/** Distinguish a reported decoder limitation from a generic file or access failure.
 * Do not infer a specific codec, HDR display capability or permanent hardware failure.
 */
internal fun localDecoderErrorLabel(code: Int?): Int? = when (code) {
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> R.string.erk_local_decoder_capability
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED -> R.string.erk_local_decoder_failure
    else -> null
}
