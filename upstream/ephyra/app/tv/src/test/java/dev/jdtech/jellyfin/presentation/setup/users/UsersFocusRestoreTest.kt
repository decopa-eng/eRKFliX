package dev.jdtech.jellyfin.presentation.setup.users

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.jdtech.jellyfin.core.presentation.dummy.dummyUser
import dev.jdtech.jellyfin.domain.common.model.toUserId
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.setup.presentation.users.UsersAction
import dev.jdtech.jellyfin.setup.presentation.users.UsersState
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #541 (ADR 0003): Back to the Users screen puts focus on what was opened from it, not on the
 * signed-in user. A SaveableStateHolder takes the screen out of the composition and back, the way
 * Navigation 3 does.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp")
class UsersFocusRestoreTest {
    private val current =
        dummyUser.copy(id = "00000000-0000-0000-0000-000000000001".toUserId(), name = "Midas")
    private val guest =
        dummyUser.copy(id = "00000000-0000-0000-0000-000000000003".toUserId(), name = "Guest")

    private var away by mutableStateOf(false)

    private fun ComposeUiTest.setUp(state: UsersState) {
        setContent {
            val stateHolder = rememberSaveableStateHolder()
            FindroidTheme {
                if (away) {
                    stateHolder.SaveableStateProvider("login") { Box {} }
                } else {
                    stateHolder.SaveableStateProvider("users") {
                        UsersScreenLayout(
                            state = state,
                            onAction = { action ->
                                when (action) {
                                    is UsersAction.OnAddClick,
                                    is UsersAction.OnChangeServerClick,
                                    is UsersAction.OnPublicUserClick -> away = true
                                    else -> Unit
                                }
                            },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private val withUsers =
        UsersState(
            users = listOf(current),
            publicUsers = listOf(guest),
            serverName = "Demo",
            currentUserId = current.id,
        )

    /** A user's face, found by the initial it shows. */
    private fun card(initial: String): SemanticsMatcher =
        isFocusable() and (hasText(initial) or hasAnyDescendant(hasText(initial)))

    private fun ComposeUiTest.openAndComeBack(matcher: SemanticsMatcher) {
        onNode(matcher).requestFocus()
        onNode(matcher).performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        away = false
        waitForIdle()
    }

    @Test
    fun firstVisitFocusesTheSignedInUser() = runComposeUiTest {
        setUp(withUsers)
        onNode(card("M")).assertIsFocused()
    }

    @Test
    fun backFromAddUserFocusesAddUser() = runComposeUiTest {
        setUp(withUsers)
        val add = hasTestTag(USERS_ADD_TAG)

        openAndComeBack(add)

        onNodeWithTag(USERS_ADD_TAG).assertIsFocused()
    }

    @Test
    fun backFromSwitchServerFocusesSwitchServer() = runComposeUiTest {
        setUp(withUsers)
        val server = hasTestTag(USERS_SERVER_TAG)

        openAndComeBack(server)

        onNodeWithTag(USERS_SERVER_TAG).assertIsFocused()
    }

    @Test
    fun backFromAPublicUserFocusesThatUser() = runComposeUiTest {
        setUp(withUsers)

        openAndComeBack(card("G"))

        onNode(card("G")).assertIsFocused()
    }

    @Test
    fun noUsersFocusesAddUser() = runComposeUiTest {
        setUp(UsersState(serverName = "Demo"))
        onNodeWithTag(USERS_ADD_TAG).assertIsFocused()
    }
}
