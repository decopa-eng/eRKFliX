package dev.jdtech.jellyfin.architecture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * R24 (#970, ADR 0003). The largest files of playback and downloads (`PlayerViewModel`,
 * `CastPlayerControllerImpl`, `CastViewModel`, `DownloaderImpl`, `DownloadQueue`) may not grow past
 * a number of lines each, listed in `architecture/size-ceilings.txt`. A reviewer cannot check that
 * a view model holds no rule; a test can check that it stops growing back while ADR 0003 moves its
 * rules to `domain` and `application`.
 *
 * Not a baseline: a file under its ceiling passes, so a change elsewhere that shrinks one of them
 * (an upstream sync, another refactor) does not have to edit the list. The PRs of ADR 0003 lower
 * the numbers as they move code out. A listed file that is gone fails, so a move or a rename
 * updates its line.
 */
class SizeCeilingTest {

    @Test
    fun `R24 the largest files of playback and downloads stay under their line ceilings`() {
        val ceilings = parseCeilings(CEILINGS.readLines())
        assertTrue(
            ceilings.keys.any { it.endsWith("/DownloadQueue.kt") } &&
                ceilings.keys.any { it.endsWith("/PlayerViewModel.kt") },
            "$CEILINGS_PATH does not list DownloadQueue and PlayerViewModel: $ceilings",
        )

        val problems = ceilings.mapNotNull { (path, ceiling) ->
            val file = ProjectTree.root.resolve(path)
            if (!file.isFile) {
                return@mapNotNull "$path is in $CEILINGS_PATH but does not exist: change " +
                    "its line to where the file went, or delete it."
            }
            val lines = file.readLines().size
            if (lines <= ceiling) {
                null
            } else {
                "$path has $lines lines, more than its ceiling of $ceiling (R24). Move a " +
                    "rule to domain or application instead of adding to the file " +
                    "(docs/architecture/adr/0003-playback-and-download-use-cases.md)."
            }
        }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    @Test
    fun `R24 finds a ceiling and a path on each line and skips comments`() {
        assertEquals(
            mapOf("a/B.kt" to 10, "c/D.kt" to 200),
            parseCeilings(listOf("# a comment", "", "10 a/B.kt", "  200   c/D.kt  ")),
        )
        for (bad in listOf("a/B.kt", "ten a/B.kt", "10", "10 a/B.kt\n10 a/B.kt")) {
            val failed = runCatching { parseCeilings(bad.lines()) }.isFailure
            assertTrue(failed, "Read a bad list without failing: $bad")
        }
    }

    private companion object {
        const val CEILINGS_PATH = "architecture/size-ceilings.txt"
        val CEILINGS = ProjectTree.root.resolve(CEILINGS_PATH)

        /**
         * The ceiling of each path. A line that is not `<number> <path>` fails, and so does a twin.
         */
        fun parseCeilings(lines: List<String>): Map<String, Int> {
            val ceilings = linkedMapOf<String, Int>()
            for (line in lines.map { it.trim() }) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                val ceiling = parts.first().toIntOrNull()
                require(parts.size == 2 && ceiling != null) {
                    "$CEILINGS_PATH: expected \"<ceiling> <path>\", got \"$line\""
                }
                require(ceilings.put(parts[1], ceiling) == null) {
                    "$CEILINGS_PATH lists ${parts[1]} twice"
                }
            }
            return ceilings
        }
    }
}
