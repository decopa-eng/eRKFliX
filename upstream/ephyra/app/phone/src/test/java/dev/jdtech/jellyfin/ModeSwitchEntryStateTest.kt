package dev.jdtech.jellyfin

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #388: a mode switch resets the incoming mode's back stack while its display is not shown. The
 * entries it drops must lose their saved state and ViewModels, as a pop would, or a later entry
 * with the same key (Login) shows the password and error typed before.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ModeSwitchEntryStateTest {
    class ScreenViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    /** Sets the text of each screen. */
    private val typeIn = mutableMapOf<NavKey, (String) -> Unit>()
    private val viewModels = mutableMapOf<NavKey, MutableList<ScreenViewModel>>()

    private var setupComplete by mutableStateOf(true)
    private lateinit var entryDecorators: ModeEntryDecorators
    private lateinit var navigationState: NavigationState
    private lateinit var navigator: Navigator
    private lateinit var setupBackStack: NavBackStack<NavKey>

    private fun AndroidComposeUiTest<ComponentActivity>.setUp() {
        setContent {
            entryDecorators = rememberModeEntryDecorators()
            navigationState =
                rememberNavigationState(
                    startRoute = HomeRoute,
                    topLevelRoutes = setOf(HomeRoute, MediaRoute),
                )
            navigator = Navigator(navigationState)
            setupBackStack = rememberNavBackStack(UsersRoute)

            val provider = entryProvider {
                entry<HomeRoute> { Screen(HomeRoute, "home") }
                entry<MediaRoute> { Screen(MediaRoute, "media") }
                entry<UsersRoute> { Screen(UsersRoute, "users") }
                entry<LoginRoute> { key -> Screen(key, "login") }
            }

            if (setupComplete) {
                NavDisplay(
                    entries =
                        navigationState.toDecoratedEntries(entryDecorators.main, provider::invoke),
                    onBack = { navigator.goBack() },
                )
            } else {
                NavDisplay(
                    backStack = setupBackStack,
                    entryDecorators = entryDecorators.setup,
                    entryProvider = provider,
                )
            }
        }
        waitForIdle()
    }

    @Composable
    private fun Screen(key: NavKey, name: String) {
        var text by rememberSaveable { mutableStateOf("") }
        val viewModel = viewModel<ScreenViewModel>()
        val instances = viewModels.getOrPut(key) { mutableListOf() }
        if (viewModel !in instances) instances += viewModel
        typeIn[key] = { text = it }
        Text("$name:$text")
    }

    private fun AndroidComposeUiTest<ComponentActivity>.type(key: NavKey, text: String) {
        runOnIdle { typeIn.getValue(key)(text) }
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.toSetup() {
        runOnIdle {
            setupComplete = false
            restartSetup(setupBackStack, UsersRoute, entryDecorators)
        }
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.toMain() {
        runOnIdle {
            setupComplete = true
            resetMainToHome(navigator, navigationState, entryDecorators)
        }
        waitForIdle()
    }

    @Test
    fun theContentKeyIsTheOneTheEntriesUse() = composeTest {
        val provider =
            entryProvider<NavKey> {
                entry<LoginRoute> {}
                entry<UsersRoute> {}
            }
        for (key in listOf(LoginRoute(), LoginRoute("demo"), UsersRoute)) {
            assertEquals(provider(key).contentKey, entryContentKey(key))
        }
    }

    @Test
    fun aSetupLoginLeftForMainComesBackEmpty() = composeTest {
        toSetup()
        runOnIdle { setupBackStack.add(LoginRoute()) }
        waitForIdle()
        type(LoginRoute(), "wrongpw1")
        onNodeWithText("login:wrongpw1").assertExists()

        // Signed in from setup Login: setup leaves with [Users, Login] on its stack.
        toMain()
        onNodeWithText("home:").assertExists()
        assertTrue(!viewModels.getValue(LoginRoute()).single().cleared)

        // Signed out, then Add user again.
        toSetup()
        runOnIdle { setupBackStack.add(LoginRoute()) }
        waitForIdle()
        onNodeWithText("login:").assertExists()
        val logins = viewModels.getValue(LoginRoute())
        assertEquals(2, logins.size)
        assertTrue(logins.first().cleared)
        assertTrue(!logins.last().cleared)
    }

    @Test
    fun aMainLoginLeftForSetupComesBackEmptyAndHomeKeepsItsState() = composeTest {
        type(HomeRoute, "scrolled")
        runOnIdle { navigator.navigate(LoginRoute()) }
        waitForIdle()
        type(LoginRoute(), "wrongpw1")
        val home = viewModels.getValue(HomeRoute).single()

        // A 401 on main Login signs the app out, then the user signs in again from setup.
        toSetup()
        toMain()
        onNodeWithText("home:scrolled").assertExists()
        assertEquals(listOf(home), viewModels.getValue(HomeRoute))
        assertTrue(!home.cleared)

        runOnIdle { navigator.navigate(LoginRoute()) }
        waitForIdle()
        onNodeWithText("login:").assertExists()
        val logins = viewModels.getValue(LoginRoute())
        assertEquals(2, logins.size)
        assertTrue(logins.first().cleared)
    }

    @Test
    fun theOtherTabsKeepTheirStateAcrossASwitch() = composeTest {
        runOnIdle { navigator.navigate(MediaRoute) }
        waitForIdle()
        type(MediaRoute, "loaded")

        toSetup()
        toMain()
        runOnIdle { navigator.navigate(MediaRoute) }
        waitForIdle()
        onNodeWithText("media:loaded").assertExists()
        assertEquals(1, viewModels.getValue(MediaRoute).size)
    }

    @Test
    fun backFromLoginStillClearsIt() = composeTest {
        runOnIdle { navigator.navigate(LoginRoute()) }
        waitForIdle()
        type(LoginRoute(), "wrongpw1")
        runOnIdle { navigator.goBack() }
        waitForIdle()
        assertTrue(viewModels.getValue(LoginRoute()).single().cleared)

        runOnIdle { navigator.navigate(LoginRoute()) }
        waitForIdle()
        onNodeWithText("login:").assertExists()
    }

    @Test
    fun discardingTwiceOrAKeyWithoutStateIsHarmless() = composeTest {
        runOnIdle {
            entryDecorators.discardSetup(listOf(LoginRoute("nobody"), LoginRoute("nobody")))
            entryDecorators.discardMain(listOf(LoginRoute("nobody")))
        }
        // A key dropped by two resets in a row, with no state created in between.
        runOnIdle { navigator.navigate(LoginRoute()) }
        waitForIdle()
        toSetup()
        toMain()
        toSetup()
        toMain()
        onNodeWithText("home:").assertExists()
        runOnIdle { entryDecorators.discardMain(listOf(LoginRoute(), LoginRoute())) }
        waitForIdle()
        onNodeWithText("home:").assertExists()
    }

    /** Runs a test in its Compose environment, on the content [setUp] sets. */
    private fun composeTest(block: suspend AndroidComposeUiTest<ComponentActivity>.() -> Unit) =
        runAndroidComposeUiTest<ComponentActivity> {
            setUp()
            block()
        }
}
