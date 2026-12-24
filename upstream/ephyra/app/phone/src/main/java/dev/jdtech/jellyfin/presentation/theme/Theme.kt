package dev.jdtech.jellyfin.presentation.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.jdtech.jellyfin.core.presentation.theme.Spacings

@Composable
fun FindroidTheme(
    darkTheme: Boolean? = true,
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = darkTheme ?: true
    val colorScheme =
        // Brand identity is fixed; wallpaper-derived dynamic colors are deliberately not used.
        if (darkTheme) darkScheme else lightScheme

    MaterialTheme(colorScheme = colorScheme, typography = Typography, shapes = shapes) {
        CompositionLocalProvider(
            LocalContentColor provides contentColorFor(MaterialTheme.colorScheme.background),
            LocalSpacings provides Spacings,
        ) {
            content()
        }
    }
}
