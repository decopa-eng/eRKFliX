package dev.jdtech.jellyfin.presentation.utils

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.utils.LocalPlaybackStopped
import dev.jdtech.jellyfin.utils.ReloadAfterSync
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * CE (#775): Favorites loads again when the sync has sent what was changed while the server was
 * away, and not on entry: its own first load does that.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ReloadAfterSyncTest {
    @Test
    fun theSyncsEndReloadsOnceAndEntryDoesNot() =
        runAndroidComposeUiTest<ComponentActivity> {
            val synced = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            var reloads = 0
            setContent {
                CompositionLocalProvider(LocalPlaybackStopped provides synced) {
                    ReloadAfterSync { reloads++ }
                }
            }
            waitForIdle()
            assertEquals(0, reloads)

            synced.tryEmit(Unit)
            waitForIdle()

            assertEquals(1, reloads)
        }
}
