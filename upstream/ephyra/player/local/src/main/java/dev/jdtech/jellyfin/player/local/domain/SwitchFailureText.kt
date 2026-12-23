package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.models.UiText
import dev.jdtech.jellyfin.utils.LoadErrorText

/**
 * CE (#825): what the toast of a failed switch says. The reason in plain words, never the
 * exception's own text (#377), which holds status lines, hosts and class names. The switch itself
 * is `StreamSwitches` in `application` (#970, step 18), which has no texts.
 */
fun switchFailureText(error: Throwable): UiText = LoadErrorText.reason(error)
