package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.domain.catalog.model.ItemPerson
import dev.jdtech.jellyfin.domain.catalog.model.ItemPersonImage
import dev.jdtech.jellyfin.domain.catalog.model.PersonKind
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #510: the genres line and the credits table under an item's overview. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS")
class InfoTextTest {
    private fun person(name: String) =
        ItemPerson(
            id = UUID.randomUUID().toString().toItemId(),
            name = name,
            type = PersonKind.DIRECTOR,
            role = "",
            image = ItemPersonImage(null, null),
        )

    @Test
    fun genresAreOneLineWithoutALabelThatAScreenReaderStillNames() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    InfoText(
                        genres = listOf("Animation", "Comedy", "Family"),
                        director = null,
                        writers = emptyList(),
                    )
                }
            }

            onNodeWithTag(INFO_GENRES_TAG)
                .assertTextEquals("Animation · Comedy · Family")
                .assertContentDescriptionEquals("Genres: Animation, Comedy, Family")
            onAllNodesWithTag(INFO_CREDIT_TAG).assertCountEquals(0)
        }

    @Test
    fun theCreditsAreATableWhoseNamesStartOnOneEdge() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    InfoText(
                        genres = emptyList(),
                        director = person("Sacha Goedegebure"),
                        writers = listOf(person("Sacha Goedegebure"), person("Ton Roosendaal")),
                        studios = listOf("Blender Foundation"),
                    )
                }
            }

            onAllNodesWithTag(INFO_CREDIT_TAG).assertCountEquals(3)
            onAllNodesWithTag(INFO_GENRES_TAG).assertCountEquals(0)
            onNodeWithText("Director", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Writers", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Studios", useUnmergedTree = true).assertIsDisplayed()

            val director = onNodeWithText("Sacha Goedegebure", useUnmergedTree = true)
            val left = director.getUnclippedBoundsInRoot().left
            onNodeWithText("Sacha Goedegebure, Ton Roosendaal", useUnmergedTree = true)
                .assertLeftPositionInRootIsEqualTo(left)
            onNodeWithText("Blender Foundation", useUnmergedTree = true)
                .assertLeftPositionInRootIsEqualTo(left)
        }

    @Test
    fun aShowNamesItsNetworks() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    InfoText(
                        genres = emptyList(),
                        director = null,
                        writers = emptyList(),
                        studios = listOf("AMC"),
                        studiosAreNetworks = true,
                    )
                }
            }

            onNodeWithText("Networks", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("AMC", useUnmergedTree = true).assertIsDisplayed()
        }

    @Test
    fun nothingToShowTakesNoSpace() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    InfoText(genres = emptyList(), director = null, writers = emptyList())
                }
            }

            onAllNodesWithTag(INFO_GENRES_TAG).assertCountEquals(0)
            onAllNodesWithTag(INFO_CREDIT_TAG).assertCountEquals(0)
        }
}
