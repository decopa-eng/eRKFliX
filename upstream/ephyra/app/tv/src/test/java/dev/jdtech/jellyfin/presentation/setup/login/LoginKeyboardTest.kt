package dev.jdtech.jellyfin.presentation.setup.login

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusDirection
import dev.jdtech.jellyfin.ce.ui.setupDpadVerticalDirection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.setup.presentation.login.LoginState
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * CE: on the TV login screen moving focus onto a text field doesn't make it editable (which opens
 * the keyboard); OK does. Text typed stays when focus moves away and back.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class LoginKeyboardTest {
    private fun field(label: String) =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText) and hasText(label)

    private val username = field("Username")
    private val password = field("Password")
    private val editable = hasSetTextAction()

    private fun ComposeUiTest.setLogin() {
        setContent {
            FindroidTheme {
                LoginScreenLayout(state = LoginState(serverName = "Ephyra Test"), onAction = {})
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.press(key: Key) {
        onNode(isFocused()).performKeyInput { pressKey(key) }
        waitForIdle()
    }

    /**
     * Focus moves as with the D-pad. Robolectric's key events don't come from a D-pad, and a text
     * field moves its cursor on arrow keys from a keyboard instead of moving focus.
     */
    private fun ComposeUiTest.focus(matcher: SemanticsMatcher) {
        onNode(matcher).performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
    }

    private fun ComposeUiTest.assertReadOnly(matcher: SemanticsMatcher) =
        onNode(matcher).assert(!editable)

    @Test
    fun `only vertical remote events request setup focus movement`() {
        fun event(code: Int, source: Int) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, 0, 0, 0, 0, source)
        assertEquals(FocusDirection.Down, setupDpadVerticalDirection(event(KeyEvent.KEYCODE_DPAD_DOWN, InputDevice.SOURCE_DPAD)))
        assertEquals(FocusDirection.Up, setupDpadVerticalDirection(event(KeyEvent.KEYCODE_DPAD_UP, InputDevice.SOURCE_DPAD)))
        assertNull(setupDpadVerticalDirection(event(KeyEvent.KEYCODE_DPAD_DOWN, InputDevice.SOURCE_KEYBOARD)))
        assertNull(setupDpadVerticalDirection(event(KeyEvent.KEYCODE_DPAD_LEFT, InputDevice.SOURCE_DPAD)))
        assertNull(setupDpadVerticalDirection(event(KeyEvent.KEYCODE_DPAD_CENTER, InputDevice.SOURCE_DPAD)))
    }

    @Test
    fun `focus on a field doesn't make it editable, OK does`() = runComposeUiTest {
        setLogin()
        onNode(username).assertIsFocused()
        assertReadOnly(username)

        focus(password)
        onNode(password).assertIsFocused()
        assertReadOnly(password)
        focus(username)
        onNode(username).assertIsFocused()
        assertReadOnly(username)

        press(Key.DirectionCenter)
        onNode(username).assertIsFocused().assert(editable)
    }

    @Test
    fun `typed text stays when focus moves away and back`() = runComposeUiTest {
        setLogin()
        press(Key.DirectionCenter)
        onNode(username).performTextInput("second")

        focus(password)
        onNode(password).assertIsFocused()
        assertReadOnly(password)
        assertReadOnly(username.and(hasText("second")))

        focus(username)
        onNode(username).assertIsFocused().assert(hasText("second"))
        assertReadOnly(username)
    }

    @Test
    fun `Next on Username moves to an editable Password`() = runComposeUiTest {
        setLogin()
        press(Key.DirectionCenter)
        onNode(username).performTextInput("second")

        onNode(username).performImeAction()
        waitForIdle()

        onNode(password).assertIsFocused().assert(editable)
        assertReadOnly(username)
    }

    @Test
    fun `a letter typed on a hardware keyboard reaches the read-only field`() = runComposeUiTest {
        setLogin()
        assertReadOnly(username)

        // In one go, as a keyboard sends them: the second arrives before the field is editable.
        onNode(username).performKeyInput {
            pressKey(Key.S)
            pressKey(Key.E)
            pressKey(Key.C)
        }
        waitForIdle()

        onNode(username).assertIsFocused().assert(editable).assert(hasText("sec"))
    }
}
