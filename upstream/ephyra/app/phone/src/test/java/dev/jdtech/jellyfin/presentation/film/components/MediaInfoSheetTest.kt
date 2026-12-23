package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.core.presentation.dummy.dummyVideoMetadata
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #510: the info chip on the badge row, and the media info it opens. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS")
class MediaInfoSheetTest {
    private fun stream(type: MediaStreamType, title: String, bitRate: Int? = null) =
        MediaStream(
            title = "",
            displayTitle = title,
            language = "eng",
            type = type,
            codec = "",
            profile = null,
            isExternal = false,
            path = null,
            channelLayout = null,
            videoRangeType = null,
            height = null,
            width = null,
            videoDoViTitle = null,
            bitRate = bitRate,
        )

    private fun source(
        name: String,
        container: String?,
        bitrate: Int?,
        vararg streams: MediaStream,
    ) =
        ItemSource(
            id = name.toMediaSourceId(),
            name = name,
            type = ItemSourceType.REMOTE,
            path = "",
            size = 0,
            mediaStreams = streams.toList(),
            container = container,
            bitrate = bitrate,
        )

    private val remux =
        source(
            "2160p Remux",
            "mkv",
            62_100_000,
            stream(MediaStreamType.VIDEO, "4K HEVC Dolby Vision", bitRate = 58_300_000),
            stream(MediaStreamType.AUDIO, "English - TrueHD 7.1"),
            stream(MediaStreamType.AUDIO, "English - Dolby Digital 5.1", bitRate = 640_000),
            stream(MediaStreamType.SUBTITLE, "English - PGSSUB"),
        )
    private val small =
        source("1080p", "mp4", 8_000_000, stream(MediaStreamType.VIDEO, "1080p H264 SDR"))

    @Test
    fun theBadgeRowWithoutAnInfoClickIsNotAButton() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent { FindroidTheme { VideoMetadataBar(dummyVideoMetadata) } }

            onAllNodesWithContentDescription("Media info").assertCountEquals(0)
            onNodeWithTag(MEDIA_INFO_CHIP_TAG).assertDoesNotExist()
        }

    @Test
    fun theWholeBadgeRowIsOneButtonThatOpensTheMediaInfo() =
        runAndroidComposeUiTest<ComponentActivity> {
            var clicks = 0
            setContent {
                FindroidTheme { VideoMetadataBar(dummyVideoMetadata, onInfoClick = { clicks++ }) }
            }

            onNodeWithTag(MEDIA_INFO_CHIP_TAG)
                .assert(hasClickAction())
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .performClick()

            assertEquals(1, clicks)
        }

    @Test
    fun oneVersionShowsItsFileAndTracksAndNoPills() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent { FindroidTheme { MediaInfoContent(listOf(remux)) } }

            onNodeWithText("Media info").assertIsDisplayed()
            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertTextEquals("MKV · 62.1 Mbps")
            onNodeWithText("4K HEVC Dolby Vision").assertIsDisplayed()
            onNodeWithText("58.3 Mbps").assertIsDisplayed()
            // Further down, and so maybe below the fold of the test window.
            onNodeWithText("English - Dolby Digital 5.1").assertExists()
            onNodeWithText("640 kbps").assertExists()
            onNodeWithText("English - PGSSUB").assertExists()
            // Two audio tracks: the heading says how many.
            onNodeWithText("2").assertExists()
            onNodeWithText("2160p Remux").assertDoesNotExist()
        }

    @Test
    fun pickingAnotherVersionShowsThatVersion() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent { FindroidTheme { MediaInfoContent(listOf(remux, small)) } }

            onNodeWithText("2160p Remux").assertIsSelected()
            onNodeWithText("1080p").assertIsNotSelected()
            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertTextEquals("MKV · 62.1 Mbps")

            onNodeWithText("1080p").performClick()

            onNodeWithText("1080p").assertIsSelected()
            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertTextEquals("MP4 · 8.0 Mbps")
            onNodeWithText("1080p H264 SDR").assertIsDisplayed()
            onNodeWithText("4K HEVC Dolby Vision").assertDoesNotExist()
        }

    @Test
    fun aShorterListAfterAReloadFallsBackToAVersionThatExists() =
        runAndroidComposeUiTest<ComponentActivity> {
            var sources by mutableStateOf(listOf(remux, small))
            setContent { FindroidTheme { MediaInfoContent(sources) } }
            onNodeWithText("1080p").performClick()

            sources = listOf(remux)
            waitForIdle()

            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertTextEquals("MKV · 62.1 Mbps")
            onNodeWithText("4K HEVC Dolby Vision").assertIsDisplayed()
        }

    @Test
    fun aVersionWithoutANameGetsItsNumber() =
        runAndroidComposeUiTest<ComponentActivity> {
            val unnamed = source(" ", "avi", null, stream(MediaStreamType.VIDEO, "480p MPEG4"))
            setContent { FindroidTheme { MediaInfoContent(listOf(small, unnamed)) } }

            onNodeWithText("2").assertIsNotSelected().performClick()

            onNodeWithText("2").assertIsSelected()
            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertTextEquals("AVI")
        }

    @Test
    fun aDownloadWithNothingButTracksShowsNoFileLine() =
        runAndroidComposeUiTest<ComponentActivity> {
            val download = source("local", null, null, stream(MediaStreamType.VIDEO, "1080p H264"))
            setContent { FindroidTheme { MediaInfoContent(listOf(download)) } }

            onNodeWithTag(MEDIA_INFO_FILE_TAG).assertDoesNotExist()
            onNodeWithText("1080p H264").assertIsDisplayed()
        }

    @Test
    fun noSourcesShowsNothing() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent { FindroidTheme { MediaInfoContent(emptyList()) } }

            onNodeWithText("Media info").assertDoesNotExist()
        }
}
