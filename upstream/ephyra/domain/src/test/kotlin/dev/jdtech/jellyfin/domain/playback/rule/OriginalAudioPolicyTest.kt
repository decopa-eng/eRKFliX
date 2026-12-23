package dev.jdtech.jellyfin.domain.playback.rule

import kotlin.test.Test
import kotlin.test.assertEquals

class OriginalAudioPolicyTest {
    private val base = OriginalAudioRequest(
        source = EncodedAudio.TRUEHD_ATMOS,
        selected = EncodedAudio.TRUEHD_ATMOS,
        route = EncodedRoute.EARC,
        advertised = setOf(EncodedAudio.TRUEHD_ATMOS),
        audioTranscoded = false,
        processingEnabled = false,
        outputSpeed = 1f,
    )

    @Test
    fun `advertised capability alone is never verified output`() {
        assertEquals(AudioOutputDecision.CANDIDATE_UNVERIFIED, decideOriginalAudio(base))
    }

    @Test
    fun `exact receiver evidence is required`() {
        for (codec in EncodedAudio.entries) {
            val request = base.copy(source = codec, selected = codec, advertised = setOf(codec))
            assertEquals(AudioOutputDecision.VERIFIED_ORIGINAL, decideOriginalAudio(request.copy(receiverObserved = codec)))
            assertEquals(AudioOutputDecision.BLOCK, decideOriginalAudio(request.copy(receiverObserved = EncodedAudio.entries.first { it != codec })))
        }
    }

    @Test
    fun `unknown audio transcode or route and lossy fallback are blocked`() {
        val invalid = listOf(
            base.copy(audioTranscoded = null),
            base.copy(audioTranscoded = true),
            base.copy(selected = EncodedAudio.EAC3_JOC),
            base.copy(selected = null),
            base.copy(advertised = emptySet()),
            base.copy(route = EncodedRoute.UNKNOWN),
            base.copy(route = EncodedRoute.OTHER),
            base.copy(route = EncodedRoute.ARC),
            base.copy(processingEnabled = true),
            base.copy(outputSpeed = 1.25f),
        )
        invalid.forEach { assertEquals(AudioOutputDecision.BLOCK, decideOriginalAudio(it)) }
    }

    @Test
    fun `ordinary ARC may be a lossy Atmos candidate`() {
        val request = base.copy(
            source = EncodedAudio.EAC3_JOC,
            selected = EncodedAudio.EAC3_JOC,
            advertised = setOf(EncodedAudio.EAC3_JOC),
            route = EncodedRoute.ARC,
        )
        assertEquals(AudioOutputDecision.CANDIDATE_UNVERIFIED, decideOriginalAudio(request))
    }
}
