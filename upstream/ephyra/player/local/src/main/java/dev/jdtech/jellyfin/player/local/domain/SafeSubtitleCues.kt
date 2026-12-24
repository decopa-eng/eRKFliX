package dev.jdtech.jellyfin.player.local.domain

/** Strict plain-text SRT only. No silent cue dropping or styling removal. */
internal object SafeSubtitleCues {
    private const val MAX_TEXT = 2 * 1024 * 1024
    private const val MAX_CUES = 20_000
    private const val MAX_CUE_TEXT = 1024
    private const val MAX_TIME = 43_200_000L
    private val stamp = Regex("""([0-9]{2}):([0-5][0-9]):([0-5][0-9]),([0-9]{3})""")
    private val timing = Regex("""([0-9]{2}:[0-5][0-9]:[0-5][0-9],[0-9]{3}) --> ([0-9]{2}:[0-5][0-9]:[0-5][0-9],[0-9]{3})""")

    data class Cue(val id: Int, val startMs: Long, val endMs: Long, val text: String)
    data class Translation(val id: Int, val text: String)

    private fun time(value: String): Long {
        val parts = requireNotNull(stamp.matchEntire(value)).groupValues
        return parts[1].toLong() * 3_600_000 + parts[2].toLong() * 60_000 +
            parts[3].toLong() * 1000 + parts[4].toLong()
    }

    private fun validText(value: String): Boolean =
        value.length in 1..MAX_CUE_TEXT && value.isNotBlank() &&
            value.lines().all { it.isNotBlank() && it == it.trimEnd() } &&
            !value.contains("-->") && value.none {
                (it.isISOControl() && it != '\n') || it in '\u202A'..'\u202E' ||
                    it in '\u2066'..'\u2069' || it == '<' || it == '>' ||
                    it == '{' || it == '}' || it == '\uFEFF' || it == '\uFFFD'
            }

    private fun validate(cues: List<Cue>) {
        require(cues.size in 1..MAX_CUES)
        require(cues.map { it.id }.toSet().size == cues.size)
        require(cues.all {
            it.id in 1..999_999_999 && it.startMs in 0 until MAX_TIME &&
                it.endMs in (it.startMs + 1)..MAX_TIME && validText(it.text)
        })
        require(cues.zipWithNext().all { (a, b) -> b.startMs >= a.startMs })
        require(cues.sumOf { it.text.length.toLong() } <= MAX_TEXT)
    }

    fun parse(source: String): List<Cue> {
        require(source.length in 1..MAX_TEXT)
        val normalized = source.removePrefix("\uFEFF").replace("\r\n", "\n")
        require('\r' !in normalized)
        val blocks = normalized.trimEnd('\n').split(Regex("\n{2,}"))
        require(blocks.size in 1..MAX_CUES)
        val cues = blocks.map { block ->
            val lines = block.split('\n')
            require(lines.size >= 3)
            require(lines[0].matches(Regex("[1-9][0-9]{0,8}")))
            val id = requireNotNull(lines[0].toIntOrNull())
            val match = requireNotNull(timing.matchEntire(lines[1]))
            Cue(id, time(match.groupValues[1]), time(match.groupValues[2]), lines.drop(2).joinToString("\n"))
        }
        validate(cues)
        return cues
    }

    /** Atomic whole-track plan; missing, extra, duplicate or reordered results reject. */
    fun translate(original: List<Cue>, results: List<Translation>): List<Cue> {
        validate(original)
        require(results.size == original.size)
        val translated = original.zip(results).map { (cue, output) ->
            require(cue.id == output.id && validText(output.text))
            cue.copy(text = output.text)
        }
        validate(translated)
        return translated
    }

    /** User-confirmed offset; no clamping or silently dropped negative/end-crossing cues. */
    fun shift(original: List<Cue>, delayMs: Long, mediaDurationMs: Long): List<Cue> {
        validate(original)
        require(delayMs in -10_000L..10_000L && mediaDurationMs in 1..MAX_TIME)
        val shifted = original.map {
            val start = it.startMs + delayMs
            val end = it.endMs + delayMs
            require(start >= 0 && end <= mediaDurationMs)
            it.copy(startMs = start, endMs = end)
        }
        validate(shifted)
        return shifted
    }

    /** Atomic drift candidate, derived from independently accepted anchors only.
     * Every cue endpoint must be inside the measured span; no extrapolation,
     * dropping, boundary clamping, partial output or source mutation. */
    fun correctDrift(original: List<Cue>, anchors: List<SubtitleDelayAnchor>, mediaDurationMs: Long): List<Cue> {
        validate(original)
        require(mediaDurationMs in 1..MAX_TIME)
        val proposal = requireNotNull(SubtitleDriftAlignment.estimate(anchors)) {
            "No reliable drift proposal"
        }
        require(proposal.lastMs <= mediaDurationMs)
        val corrected = original.map { cue ->
            require(cue.endMs <= mediaDurationMs)
            val start = requireNotNull(proposal.correctedTimeMs(cue.startMs))
            val end = requireNotNull(proposal.correctedTimeMs(cue.endMs))
            require(start >= 0 && end > start && end <= mediaDurationMs)
            cue.copy(startMs = start, endMs = end)
        }
        validate(corrected)
        // Ensure the complete corrected sidecar can be represented before returning.
        render(corrected)
        return corrected
    }

    private fun formatTime(ms: Long): String {
        fun padded(n: Long, digits: Int) = n.toString().padStart(digits, '0')
        return padded(ms / 3_600_000, 2) + ":" + padded(ms / 60_000 % 60, 2) +
            ":" + padded(ms / 1000 % 60, 2) + "," + padded(ms % 1000, 3)
    }

    fun render(cues: List<Cue>): String {
        validate(cues)
        return buildString {
            for (cue in cues) {
                append(cue.id).append('\n')
                append(formatTime(cue.startMs)).append(" --> ").append(formatTime(cue.endMs)).append('\n')
                append(cue.text).append("\n\n")
                require(length <= MAX_TEXT)
            }
        }
    }
}
