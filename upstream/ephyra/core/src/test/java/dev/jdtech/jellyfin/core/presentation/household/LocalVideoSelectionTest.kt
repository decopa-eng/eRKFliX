package dev.jdtech.jellyfin.core.presentation.household

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@OptIn(UnstableApi::class)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class LocalVideoSelectionTest {
    private fun group(id: String, sizes: List<Pair<Int,Int>>, support: IntArray = IntArray(sizes.size) { C.FORMAT_HANDLED }): Tracks.Group {
        val formats = sizes.mapIndexed { index, size ->
            Format.Builder().setId("$id-$index").setSampleMimeType("video/avc")
                .setWidth(size.first).setHeight(size.second).build()
        }.toTypedArray()
        return Tracks.Group(TrackGroup(id,*formats), sizes.size > 1, support, BooleanArray(sizes.size))
    }

    @Test fun onlyActualSupportedKnownDimensionsAreListed() {
        val g = group("video", listOf(1280 to 720,1920 to 1080,2560 to 1440,3840 to 2160,0 to 0),
            intArrayOf(C.FORMAT_HANDLED,C.FORMAT_HANDLED,C.FORMAT_EXCEEDS_CAPABILITIES,C.FORMAT_HANDLED,C.FORMAT_HANDLED))
        val choices = localVideoChoices(Tracks(listOf(g)))
        assertEquals(listOf(0,1,3),choices.map { it.index })
        assertTrue(choices[2].title.endsWith("3840 × 2160"))
        assertFalse(choices.any { "1440" in it.title })
    }

    @Test fun singleSourceDoesNotInventQualityLadder() {
        val g = group("single",listOf(1920 to 1080))
        assertEquals(1,localVideoChoices(Tracks(listOf(g))).size)
        assertTrue(localVideoChoices(Tracks.EMPTY).isEmpty())
    }

    @Test fun explicitVideoOverrideAndAutoPreserveOtherTrackPolicy() {
        val g = group("video",listOf(1280 to 720,3840 to 2160))
        val audio = TrackGroup("audio",Format.Builder().setSampleMimeType("audio/aac").build())
        val original = TrackSelectionParameters.DEFAULT.buildUpon()
            .setPreferredTextLanguage("tr").setPreferredAudioLanguage("en")
            .setOverrideForType(TrackSelectionOverride(audio,0)).build()
        val tracks = Tracks(listOf(g))
        val chosen = requireNotNull(localVideoSelection(original,tracks,localVideoChoices(tracks).last()))
        assertEquals(listOf(1),chosen.overrides.getValue(g.mediaTrackGroup).trackIndices)
        assertEquals(original.overrides.getValue(audio),chosen.overrides.getValue(audio))
        assertEquals(original.preferredAudioLanguages,chosen.preferredAudioLanguages)
        assertEquals(original.preferredTextLanguages,chosen.preferredTextLanguages)
        assertEquals(original,localVideoSelection(chosen,tracks,null))
    }

    @Test fun staleUnsupportedOrAmbiguousChoiceDoesNotChangeParameters() {
        val g = group("video",listOf(1920 to 1080))
        val choice = localVideoChoices(Tracks(listOf(g))).single()
        val p = TrackSelectionParameters.DEFAULT
        assertNull(localVideoSelection(p,Tracks.EMPTY,choice))
        assertNull(localVideoSelection(p,Tracks(listOf(group("other",listOf(1920 to 1080)))),choice))
        assertNull(localVideoSelection(p,Tracks(listOf(group("video",listOf(1920 to 1080),intArrayOf(C.FORMAT_EXCEEDS_CAPABILITIES)))),choice))
        assertNull(localVideoSelection(p,Tracks(listOf(g,g)),choice))
    }

    @Test fun explicitSelectionCannotEnableDisabledVideo() {
        val g = group("video",listOf(1920 to 1080))
        val tracks = Tracks(listOf(g))
        val p = TrackSelectionParameters.DEFAULT.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,true).build()
        assertNull(localVideoSelection(p,tracks,localVideoChoices(tracks).single()))
        assertTrue(C.TRACK_TYPE_VIDEO in requireNotNull(localVideoSelection(p,tracks,null)).disabledTrackTypes)
    }
}
