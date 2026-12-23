package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toUserId
import dev.jdtech.jellyfin.domain.playback.model.SeriesTrackPreference
import dev.jdtech.jellyfin.domain.playback.rule.StoredChoice
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/**
 * #596: a movie has no saved track choice, so a track picked by hand was lost whenever the stream
 * was loaded again (a quality switch). The picks of the open player are kept per item.
 */
class SessionTrackPicksTest {
    private val movie = UUID.randomUUID().toString().toItemId()
    private val dutch = TrackPick(TrackKind.AUDIO, StoredChoice("nld", "Dutch 5.1", 0))
    private val german = TrackPick(TrackKind.SUBTITLE, StoredChoice("deu", "External", 0))

    @Test
    fun `an item nothing was picked in has no picks`() {
        assertEquals(emptyList<TrackPick>(), SessionTrackPicks().of(movie))
    }

    @Test
    fun `audio and subtitles are kept next to each other`() {
        val picks = SessionTrackPicks()
        picks.remember(movie, dutch)
        picks.remember(movie, german)

        assertEquals(listOf(dutch, german), picks.of(movie))
    }

    @Test
    fun `a later pick of the same kind replaces the earlier one`() {
        val picks = SessionTrackPicks()
        picks.remember(movie, german)
        val off = TrackPick(TrackKind.SUBTITLE, null)
        picks.remember(movie, off)

        assertEquals(listOf(off), picks.of(movie))
    }

    @Test
    fun `picks belong to one item`() {
        val picks = SessionTrackPicks()
        picks.remember(movie, dutch)

        assertEquals(emptyList<TrackPick>(), picks.of(UUID.randomUUID().toString().toItemId()))
    }

    @Test
    fun `a forgotten pick leaves the other kind alone`() {
        val picks = SessionTrackPicks()
        picks.remember(movie, dutch)
        picks.remember(movie, german)
        picks.forget(movie, TrackKind.AUDIO)
        picks.forget(UUID.randomUUID().toString().toItemId(), TrackKind.SUBTITLE)

        assertEquals(listOf(german), picks.of(movie))
    }

    @Test
    fun `a choice is applied again when the item gets more tracks, and not otherwise`() {
        // mpv: the stream's own tracks first, the subtitle files after them.
        val first = trackPreferenceKey("item", 1)
        assertEquals(first, trackPreferenceKey("item", 1))
        assertNotEquals(first, trackPreferenceKey("item", 4))
        assertNotEquals(first, trackPreferenceKey("other", 1))
    }

    @Test
    fun `a saved series choice becomes the same kind of pick`() {
        val userId = UUID.randomUUID().toString().toUserId()
        val seriesId = UUID.randomUUID().toString().toItemId()
        val audio =
            SeriesTrackPreference(
                userId,
                seriesId,
                TrackKind.AUDIO.storedType,
                disabled = false,
                language = "nld",
                title = "Dutch 5.1",
                positionInLanguage = 0,
            )
        val subtitlesOff =
            SeriesTrackPreference(userId, seriesId, TrackKind.SUBTITLE.storedType, disabled = true)

        assertEquals(dutch, audio.toTrackPick())
        assertEquals(TrackPick(TrackKind.SUBTITLE, null), subtitlesOff.toTrackPick())
    }

    @Test
    fun `a saved choice of a track type no choice keeps is no pick`() {
        // Not written by the app: it saves audio and subtitles only (#970, step 16).
        val video =
            SeriesTrackPreference(
                UUID.randomUUID().toString().toUserId(),
                UUID.randomUUID().toString().toItemId(),
                trackType = 2,
                disabled = false,
                language = "eng",
            )

        assertNull(video.toTrackPick())
    }
}
