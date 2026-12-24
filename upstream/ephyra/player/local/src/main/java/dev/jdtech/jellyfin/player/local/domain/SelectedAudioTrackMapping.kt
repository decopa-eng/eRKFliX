package dev.jdtech.jellyfin.player.local.domain

/** Conservative metadata bijection for local AAC tracks; not a universal
 * container-track ID equivalence. No index, ordinal, title or bitrate guess.
 */
internal object SelectedAudioTrackMapping {
    data class Signature(val mime: String?, val language: String?, val sampleRate: Int, val channels: Int)
    data class ExtractorTrack(val index: Int, val signature: Signature)
    private data class Key(val language: String, val rate: Int, val channels: Int)

    private fun key(signature: Signature): Key? {
        if (signature.mime != "audio/mp4a-latm" ||
            signature.sampleRate !in setOf(16000,48000) || signature.channels !in 1..2) return null
        val language = when (signature.language?.lowercase()) {
            "en", "eng" -> "eng"
            "tr", "tur" -> "tur"
            else -> return null
        }
        return Key(language,signature.sampleRate,signature.channels)
    }

    fun resolve(
        playerTracks: List<Signature>,
        selectedIndex: Int,
        extractorTracks: List<ExtractorTrack>,
    ): Int? {
        if (playerTracks.size !in 1..8 || playerTracks.size != extractorTracks.size ||
            selectedIndex !in playerTracks.indices ||
            extractorTracks.any { it.index < 0 } ||
            extractorTracks.map { it.index }.toSet().size != extractorTracks.size) return null
        val player = playerTracks.map { key(it) ?: return null }
        val extractor = extractorTracks.map { key(it.signature) ?: return null }
        if (player.toSet().size != player.size || extractor.toSet().size != extractor.size ||
            player.toSet() != extractor.toSet()) return null
        return extractorTracks[extractor.indexOf(player[selectedIndex])].index
    }
}
