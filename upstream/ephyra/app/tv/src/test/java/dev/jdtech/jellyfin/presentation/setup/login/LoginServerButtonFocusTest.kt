package dev.jdtech.jellyfin.presentation.setup.login

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.setup.presentation.login.LoginState
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Down and Left from the server button in the top corner of the TV login screen go back to the
 * form, to the element that was left (#557).
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class LoginServerButtonFocusTest {
    // A text field, also while it is read-only (it takes text after OK).
    private val username =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText) and hasText("Username")
    private val loginButton = hasText("Login") and hasClickAction()
    private val quickConnectButton = hasText("Quick Connect") and hasClickAction()

    private fun ComposeUiTest.setLogin() {
        setContent {
            FindroidTheme {
                LoginScreenLayout(
                    state =
                        LoginState(
                            serverName = "Ephyra Test",
                            quickConnectEnabled = true,
                            disclaimer = AnnotatedString("A disclaimer under the form."),
                        ),
                    onAction = {},
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.press(key: Key) {
        onNode(isFocused()).performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.focus(matcher: SemanticsMatcher) {
        onNode(matcher).performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
    }

    private fun ComposeUiTest.assertServerButtonFocused() =
        onNodeWithTag(LOGIN_SERVER_BUTTON_TAG).assertIsFocused()

    @Test
    fun `Down from the server button goes to Username the first time`() = runComposeUiTest {
        setLogin()
        onNode(username).assertIsFocused()
        focus(hasTestTag(LOGIN_SERVER_BUTTON_TAG))
        assertServerButtonFocused()

        press(Key.DirectionDown)

        onNode(username).assertIsFocused()
    }

    @Test
    fun `Left from the server button goes to Username the first time`() = runComposeUiTest {
        setLogin()
        focus(hasTestTag(LOGIN_SERVER_BUTTON_TAG))

        press(Key.DirectionLeft)

        onNode(username).assertIsFocused()
    }

    @Test
    fun `Right from Login reaches the server button, and Left and Down return to Login`() =
        runComposeUiTest {
            setLogin()
            focus(loginButton)

            press(Key.DirectionRight)
            assertServerButtonFocused()
            press(Key.DirectionLeft)
            onNode(loginButton).assertIsFocused()

            press(Key.DirectionRight)
            assertServerButtonFocused()
            press(Key.DirectionDown)
            onNode(loginButton).assertIsFocused()
        }

    @Test
    fun `Right from Quick Connect reaches the server button, and Left returns to it`() =
        runComposeUiTest {
            setLogin()
            focus(quickConnectButton)

            press(Key.DirectionRight)
            assertServerButtonFocused()
            press(Key.DirectionLeft)

            onNode(quickConnectButton).assertIsFocused()
        }
}
