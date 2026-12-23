package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.dummy.dummyUser
import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.common.model.toUserId
import dev.jdtech.jellyfin.domain.server.model.User
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.setup.R as SetupR
import dev.jdtech.jellyfin.setup.presentation.users.UsersState
import java.util.UUID
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #440: the profile sheet opens fully, so with a second user in a short landscape window the other
 * users show at once, and the sheet scrolls to Add user and Settings when they do not fit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w891dp-h411dp-land")
class ProfileBottomSheetTest {
    private fun AndroidComposeUiTest<ComponentActivity>.string(id: Int) = activity!!.getString(id)

    private fun AndroidComposeUiTest<ComponentActivity>.showSheet() {
        val other =
            User(
                id = UUID.randomUUID().toString().toUserId(),
                name = "Alice",
                serverId = "".toServerId(),
            )
        setContent {
            FindroidTheme {
                ProfileBottomSheetLayout(
                    state =
                        UsersState(
                            users = listOf(dummyUser, other),
                            serverName = "Jellyfin",
                            currentUserId = dummyUser.id,
                        ),
                    onSwitchServer = {},
                    onPublicUserClick = {},
                    onAddUser = {},
                    onSettings = {},
                    onUserClick = {},
                    onDismissRequest = {},
                )
            }
        }
        mainClock.advanceTimeBy(2_000)
        waitForIdle()
    }

    @Test
    fun `in landscape the sheet opens fully and shows the other user`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showSheet()

            onNodeWithText(string(SetupR.string.ce_users_switch_user)).assertIsDisplayed()
            onNodeWithText("Alice").assertIsDisplayed()
        }

    @Test
    fun `in landscape Add user and Settings can be scrolled to in the sheet`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showSheet()

            onNodeWithText(string(SetupR.string.users_btn_add_user))
                .performScrollTo()
                .assertIsDisplayed()
            onNodeWithText(string(CoreR.string.title_settings))
                .performScrollTo()
                .assertIsDisplayed()
        }
}
