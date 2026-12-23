package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.dummy.dummyPerson
import dev.jdtech.jellyfin.domain.catalog.model.ItemPerson
import dev.jdtech.jellyfin.domain.catalog.model.ItemPersonImage
import java.io.File
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #389: a cast card opens the person wherever it is tapped. The name and role under the photo used
 * to take the tap themselves and do nothing. #396: a card without a photo shows the person icon.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class PersonItemTest {
    private var clicks = 0

    @Test
    fun `tapping the photo opens the person`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show()

            onNodeWithContentDescription(
                    activity!!.getString(CoreR.string.person_image_description, dummyPerson.name),
                    useUnmergedTree = true,
                )
                .performClick()

            assertEquals(1, clicks)
        }

    @Test
    fun `tapping the name opens the person`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show()

            onNodeWithText(dummyPerson.name, useUnmergedTree = true).performClick()

            assertEquals(1, clicks)
        }

    @Test
    fun `tapping the role opens the person`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show()

            onNodeWithText(dummyPerson.role, useUnmergedTree = true).performClick()

            assertEquals(1, clicks)
        }

    @Test
    fun `the card is one click target`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show()

            onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        }

    @Test
    fun `a disabled card opens nothing`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(enabled = false)

            onNodeWithText(dummyPerson.name, useUnmergedTree = true).performClick()
            onNodeWithText(dummyPerson.role, useUnmergedTree = true).performClick()

            assertEquals(0, clicks)
        }

    @Test
    fun `a person without a photo gets the person icon`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(person = withPhoto(null))

            onNodeWithTag(PersonPhotoPlaceholderTag, useUnmergedTree = true).assertExists()
            onNodeWithContentDescription(
                    activity!!.getString(CoreR.string.person_image_description, dummyPerson.name),
                    useUnmergedTree = true,
                )
                .assertExists()
        }

    @Test
    fun `a photo that fails to load gives way to the person icon`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(person = withPhoto(Uri.fromFile(File("/does/not/exist.jpg")).toString()))

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag(PersonPhotoPlaceholderTag, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }

    private fun withPhoto(uri: String?) =
        dummyPerson.copy(image = ItemPersonImage(uri = uri, blurHash = null))

    private fun AndroidComposeUiTest<ComponentActivity>.show(
        person: ItemPerson = dummyPerson,
        enabled: Boolean = true,
    ) {
        setContent { PersonItem(person = person, onClick = { clicks++ }, enabled = enabled) }
    }
}
