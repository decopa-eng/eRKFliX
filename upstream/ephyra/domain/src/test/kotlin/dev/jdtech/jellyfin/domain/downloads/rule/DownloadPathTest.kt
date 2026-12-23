package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.asString
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/** CE (#1068, #1079): where a downloaded movie, home video, music video or episode is written. */
class DownloadPathTest {
    private val source = "0f0e0d0c0b0a09080706050403020100".toMediaSourceId()

    @Test
    fun `two items with the same name and no year get their own folder`() {
        val first = movie("00000000000000000000000000000001", "Clip", year = null)
        val second = movie("00000000000000000000000000000002", "Clip", year = null)

        assertNotEquals(
            buildDownloadPath(first, source, "mp4"),
            buildDownloadPath(second, source, "mp4"),
        )
    }

    @Test
    fun `the folder keeps the readable name, the file has no id`() {
        val item = movie("00000000000000000000000000000003", "Big: Movie?", year = 2024)

        assertEquals(
            "Big Movie (2024) [${item.id.asString()}]/Big Movie (2024).mkv",
            buildDownloadPath(item, source, "mkv"),
        )
    }

    @Test
    fun `a very long title still gives names that fit in 255 bytes`() {
        val item = movie("00000000000000000000000000000004", "Ä".repeat(300), year = 2024)

        val (folder, file) = buildDownloadPath(item, source, "mkv").split("/")

        assertTrue(folder.toByteArray(Charsets.UTF_8).size <= 255, folder)
        assertTrue("$file.download".toByteArray(Charsets.UTF_8).size <= 255, file)
        assertTrue(folder.endsWith("(2024) [${item.id.asString()}]"))
    }

    @Test
    fun `episodes of two shows with the same name get their own folder`() {
        val first = episode("00000000000000000000000000000011", seriesId = SERIES_A)
        val second = episode("00000000000000000000000000000012", seriesId = SERIES_B)

        assertNotEquals(
            buildDownloadPath(first, source, "mkv"),
            buildDownloadPath(second, source, "mkv"),
        )
    }

    @Test
    fun `two episodes of one show with the same number and name get their own file`() {
        val long = "Ö".repeat(300)
        val first = episode("00000000000000000000000000000015", seriesId = SERIES_A, name = long)
        val second = episode("00000000000000000000000000000016", seriesId = SERIES_A, name = long)

        assertNotEquals(
            buildDownloadPath(first, source, "mkv"),
            buildDownloadPath(second, source, "mkv"),
        )
    }

    @Test
    fun `an episode keeps the readable series, season and episode names`() {
        val item = episode("00000000000000000000000000000013", seriesId = SERIES_A)

        assertEquals(
            "Bluey Show [$SERIES_A]/S01/S01E05 - Name [${item.id.asString()}].mkv",
            buildDownloadPath(item, source, "mkv"),
        )
    }

    @Test
    fun `a very long series or episode name still fits in 255 bytes`() {
        val item =
            episode(
                "00000000000000000000000000000014",
                seriesId = SERIES_A,
                seriesName = "Ä".repeat(300),
                name = "Ö".repeat(300),
            )

        val (series, _, file) = buildDownloadPath(item, source, "mkv").split("/")

        assertTrue(series.toByteArray(Charsets.UTF_8).size <= 255, series)
        assertTrue("$file.download".toByteArray(Charsets.UTF_8).size <= 255, file)
        assertTrue(series.endsWith("[$SERIES_A]"))
        assertTrue(file.endsWith("[${item.id.asString()}].mkv"), file)
    }

    @Test
    fun `a title is never cut in the middle of a character`() {
        assertEquals("ab", "abÄ".takeUtf8Bytes(3))
        assertEquals("abÄ", "abÄ".takeUtf8Bytes(4))
        assertEquals("a", "a😀".takeUtf8Bytes(4))
    }

    private fun episode(
        id: String,
        seriesId: String,
        seriesName: String = "Bluey: Show",
        name: String = "Name",
    ) =
        Episode(
            id = id.toItemId(),
            name = name,
            originalTitle = null,
            overview = "",
            indexNumber = 5,
            indexNumberEnd = null,
            parentIndexNumber = 1,
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = true,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = seriesId.toItemId(),
            seriesName = seriesName,
            seasonId = "000000000000000000000000000000ff".toItemId(),
            seasonName = null,
            communityRating = null,
            people = emptyList(),
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )

    private companion object {
        const val SERIES_A = "000000000000000000000000000000a1"
        const val SERIES_B = "000000000000000000000000000000b2"
    }

    private fun movie(id: String, name: String, year: Int?) =
        Movie(
            id = id.toItemId(),
            name = name,
            originalTitle = null,
            overview = "",
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = true,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            people = emptyList(),
            genres = emptyList(),
            communityRating = null,
            officialRating = null,
            status = "",
            productionYear = year,
            endDate = null,
            trailer = null,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )
}
