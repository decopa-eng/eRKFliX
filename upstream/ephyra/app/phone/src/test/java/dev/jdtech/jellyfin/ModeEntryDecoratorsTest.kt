package dev.jdtech.jellyfin

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #381: removing the current user from Settings, Users switches [NavigationRoot] from the main to
 * the setup [NavDisplay] while the main back stack still holds [UsersRoute], and setup restarts on
 * [UsersRoute] too. The two displays must not register that key in the same saved state holder.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ModeEntryDecoratorsTest {
    @Test
    fun switchingToSetupWhileMainHoldsTheSameRouteDoesNotCrash() =
        runAndroidComposeUiTest<ComponentActivity> {
            var setupComplete by mutableStateOf(true)

            setContent {
                val entryDecorators = rememberModeEntryDecorators()
                val mainBackStack = rememberNavBackStack(HomeRoute, UsersRoute)
                val setupBackStack = rememberNavBackStack(UsersRoute)
                val provider = entryProvider {
                    entry<HomeRoute> { Text("home") }
                    entry<UsersRoute> { Text("users") }
                }

                if (setupComplete) {
                    NavDisplay(
                        backStack = mainBackStack,
                        entryDecorators = entryDecorators.main,
                        entryProvider = provider,
                    )
                } else {
                    NavDisplay(
                        backStack = setupBackStack,
                        entryDecorators = entryDecorators.setup,
                        entryProvider = provider,
                    )
                }
            }
            onNodeWithText("users").assertIsDisplayed()

            // The current user was removed: setup is no longer complete.
            setupComplete = false
            waitForIdle()
            onNodeWithText("users").assertIsDisplayed()

            // Signed in again, and back to setup once more.
            setupComplete = true
            waitForIdle()
            setupComplete = false
            waitForIdle()
            onNodeWithText("users").assertIsDisplayed()
        }
}
