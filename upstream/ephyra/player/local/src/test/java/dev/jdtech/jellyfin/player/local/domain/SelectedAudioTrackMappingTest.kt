package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.player.local.domain.SelectedAudioTrackMapping as Mapping
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class SelectedAudioTrackMappingTest {
    private val en = Mapping.Signature("audio/mp4a-latm","en",48000,1)
    private val tr = en.copy(language="tr")
    private val player = listOf(en,tr)
    private val extractor = listOf(Mapping.ExtractorTrack(3,tr.copy(language="tur")),Mapping.ExtractorTrack(1,en.copy(language="eng")))

    @Test
    fun orderAndContainerIndicesAreNotAssumed() {
        assertEquals(1,Mapping.resolve(player,0,extractor))
        assertEquals(3,Mapping.resolve(player,1,extractor))
    }
    @Test
    fun duplicateSignaturesRejectEvenWithDistinctIndices() {
        assertNull(Mapping.resolve(listOf(en,en),0,listOf(Mapping.ExtractorTrack(1,en),Mapping.ExtractorTrack(2,en))))
    }
    @Test
    fun missingUnknownAndConflictingLanguageReject() {
        for (bad in listOf(null,"und","fr","en-US","")) {
            assertNull(Mapping.resolve(listOf(en,tr.copy(language=bad)),0,extractor))
        }
        assertNull(Mapping.resolve(player,0,extractor.map { it.copy(signature=it.signature.copy(language="eng")) }))
    }
    @Test
    fun formatMismatchAndUnsupportedFormatReject() {
        assertNull(Mapping.resolve(listOf(en.copy(sampleRate=16000),tr),0,extractor))
        assertNull(Mapping.resolve(listOf(en.copy(channels=2),tr),0,extractor))
        assertNull(Mapping.resolve(listOf(en.copy(mime="audio/ac3"),tr),0,extractor))
    }
    @Test
    fun incompleteInventoryOrInvalidIndexReject() {
        assertNull(Mapping.resolve(player,0,extractor.take(1)))
        assertNull(Mapping.resolve(player,-1,extractor))
        assertNull(Mapping.resolve(player,2,extractor))
        assertNull(Mapping.resolve(player,0,extractor.map { it.copy(index=1) }))
    }
}
