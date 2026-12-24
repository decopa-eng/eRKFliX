package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdCaptionHeight
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdCaptionPreset

internal val HouseholdCaptionHeight.paddingFraction: Float
    get() = when (this) {
        HouseholdCaptionHeight.NORMAL -> 0.08f
        HouseholdCaptionHeight.RAISED -> 0.16f
        HouseholdCaptionHeight.HIGH -> 0.24f
    }

/** Null means Android's caption style, not a forced custom style. */
@OptIn(UnstableApi::class)
internal fun HouseholdCaptionPreset.captionStyle(): CaptionStyleCompat? {
    if (this == HouseholdCaptionPreset.SYSTEM) return null
    return CaptionStyleCompat(
        if (this == HouseholdCaptionPreset.YELLOW_OUTLINE) 0xFFFFFF00.toInt() else 0xFFFFFFFF.toInt(),
        if (this == HouseholdCaptionPreset.WHITE_BACKGROUND) 0xCC000000.toInt() else 0x00000000,
        0x00000000,
        if (this == HouseholdCaptionPreset.WHITE_BACKGROUND) CaptionStyleCompat.EDGE_TYPE_NONE
        else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
        0xFF000000.toInt(),
        null,
    )
}

@OptIn(UnstableApi::class)
internal fun LocalPresentationSettings.applyLocalCaptionAppearance(view: SubtitleView) {
    val custom = captionPreset.captionStyle()
    if (custom == null) view.setUserDefaultStyle() else view.setStyle(custom)
    // User-selected presets override authored text styling only by explicit choice.
    view.setApplyEmbeddedStyles(custom == null)
    view.setApplyEmbeddedFontSizes(custom == null)
    // Media3 applies this only to cues without an authored line position.
    view.setBottomPaddingFraction(captionHeight.paddingFraction)
}

private fun presetLabel(preset: HouseholdCaptionPreset): Int = when (preset) {
    HouseholdCaptionPreset.SYSTEM -> R.string.erk_caption_system
    HouseholdCaptionPreset.WHITE_OUTLINE -> R.string.erk_caption_white_outline
    HouseholdCaptionPreset.YELLOW_OUTLINE -> R.string.erk_caption_yellow_outline
    HouseholdCaptionPreset.WHITE_BACKGROUND -> R.string.erk_caption_white_background
}
private fun heightLabel(height: HouseholdCaptionHeight): Int = when (height) {
    HouseholdCaptionHeight.NORMAL -> R.string.erk_caption_height_normal
    HouseholdCaptionHeight.RAISED -> R.string.erk_caption_height_raised
    HouseholdCaptionHeight.HIGH -> R.string.erk_caption_height_high
}

@Composable
internal fun LocalSubtitleAppearanceDialog(
    settings: LocalPresentationSettings,
    onSettingsChange: (LocalPresentationSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.erk_caption_appearance))
                Text(stringResource(R.string.erk_caption_current_style, stringResource(presetLabel(settings.captionPreset))),
                    style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.erk_caption_current_height, stringResource(heightLabel(settings.captionHeight))),
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.erk_caption_style), style = MaterialTheme.typography.titleMedium)
                for (preset in HouseholdCaptionPreset.entries) {
                    TextButton(
                        enabled = settings.captionPreset != preset,
                        onClick = { onSettingsChange(settings.copy(captionPreset = preset)) },
                    ) { Text(stringResource(presetLabel(preset))) }
                }
                Text(stringResource(R.string.erk_caption_height), style = MaterialTheme.typography.titleMedium)
                for (height in HouseholdCaptionHeight.entries) {
                    TextButton(
                        enabled = settings.captionHeight != height,
                        onClick = { onSettingsChange(settings.copy(captionHeight = height)) },
                    ) { Text(stringResource(heightLabel(height))) }
                }
                Text(stringResource(R.string.erk_caption_limits), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.erk_tracks_done)) }
        },
    )
}
