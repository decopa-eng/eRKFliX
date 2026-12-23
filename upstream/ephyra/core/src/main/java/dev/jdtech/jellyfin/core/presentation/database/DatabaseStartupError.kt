package dev.jdtech.jellyfin.core.presentation.database

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.core.presentation.theme.Spacings

@Composable
fun DatabaseStartupError() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacings.large),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.ce_database_open_error),
                textAlign = TextAlign.Center,
            )
        }
    }
}
