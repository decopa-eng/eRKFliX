package dev.jdtech.jellyfin.utils

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * When [ReloadOnResume] reloads: on the screen's appearance, and on a later resume of the app only
 * when the screen is out of date. CE (#660): on TV a later resume is the TV waking from standby or
 * the screensaver.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ReloadOnResumeTest {
    private val app = TestLifecycleOwner()
    private var outOfDate = true
    private var reloads = 0

    private fun reload() {
        reloads++
        outOfDate = false
    }

    /** The app goes to the background (standby, the screensaver) and comes back. */
    private fun ComposeUiTest.sleepAndWake() {
        runOnIdle {
            for (event in
                listOf(
                    Lifecycle.Event.ON_PAUSE,
                    Lifecycle.Event.ON_STOP,
                    Lifecycle.Event.ON_START,
                    Lifecycle.Event.ON_RESUME,
                )) {
                app.registry.handleLifecycleEvent(event)
            }
        }
        waitForIdle()
    }

    @Test
    fun `a screen loads when it appears, and on a later resume only when out of date`() =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides app) {
                    ReloadOnResume(shouldReload = { outOfDate }) { reload() }
                }
            }
            waitForIdle()
            assertEquals(1, reloads)

            sleepAndWake()
            assertEquals(1, reloads)

            outOfDate = true
            sleepAndWake()
            assertEquals(2, reloads)
        }

    @Test
    fun `a screen that loads by itself is left alone when it appears, and reloaded on a later resume`() =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides app) {
                    ReloadOnResume(shouldReload = { outOfDate }, loadOnEntry = false) { reload() }
                }
            }
            waitForIdle()
            assertEquals(0, reloads)

            sleepAndWake()
            assertEquals(1, reloads)

            sleepAndWake()
            assertEquals(1, reloads)
        }

    @Test
    fun `coming back to the screen is appearing again, not a resume`() = runComposeUiTest {
        var shown by mutableStateOf(true)
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides app) {
                if (shown) {
                    ReloadOnResume(shouldReload = { outOfDate }, loadOnEntry = false) { reload() }
                }
            }
        }
        waitForIdle()

        // Another screen on top (the player), then back.
        shown = false
        waitForIdle()
        shown = true
        waitForIdle()
        assertEquals(0, reloads)

        sleepAndWake()
        assertEquals(1, reloads)
    }
}

/** An app that is in the foreground, moved by hand. */
private class TestLifecycleOwner : LifecycleOwner {
    // Unsafe: the test moves it from the test thread.
    val registry: LifecycleRegistry =
        LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    override val lifecycle: Lifecycle
        get() = registry
}
