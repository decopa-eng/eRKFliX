package dev.jdtech.jellyfin.domain.downloads.rule

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * The finalize table of ADR 0003 step 8: the steps of a video's finalize (F rows) and of an
 * external track's (T rows), as `DownloaderImpl` took them before they moved here. The row is the
 * start of the test's name. `DownloadFinalizeFailureTest` and `SubtitleFinalizeTest` in `downloads`
 * run the same steps on Robolectric, with the files and Room.
 */
class FinalizeStepsTest {

    private fun facts(partial: Boolean = true, renamed: Boolean = false, done: Boolean = false) =
        FinalizeFacts(partial = partial, renamedAlready = renamed, transferSucceeded = done)

    @Test
    fun `F1 a row with its final name is finalized, whatever the disk and the engine say`() {
        for (renamed in listOf(false, true)) for (done in listOf(false, true)) {
            assertEquals(
                SourceFinalize.AlreadyFinal,
                sourceFinalize(facts(partial = false, renamed = renamed, done = done)),
            )
        }
    }

    @Test
    fun `F2 a file renamed earlier is recorded, finished transfer or not`() {
        assertEquals(SourceFinalize.RecordRename, sourceFinalize(facts(renamed = true)))
        assertEquals(
            SourceFinalize.RecordRename,
            sourceFinalize(facts(renamed = true, done = true)),
        )
    }

    @Test
    fun `F3 a transfer the engine has not finished is not finalized`() {
        assertEquals(SourceFinalize.NotFinished, sourceFinalize(facts()))
    }

    @Test
    fun `F4 a finished transfer is renamed`() {
        assertEquals(SourceFinalize.Rename, sourceFinalize(facts(done = true)))
    }

    @Test
    fun `F5 a failed rename keeps the file and the row for Retry`() {
        assertEquals(AfterSourceRename.KeepForRetry, afterSourceRename(renamed = false))
    }

    @Test
    fun `F6 a rename is followed by the trickplay and the row`() {
        assertEquals(AfterSourceRename.WriteRow, afterSourceRename(renamed = true))
    }

    @Test
    fun `F7 a failed row write renames the file back`() {
        assertEquals(AfterSourceRowWrite.RenameBack, afterSourceRowWrite(written = false))
    }

    @Test
    fun `F8 a written row drops the engine task and finalizes the subtitles`() {
        assertEquals(AfterSourceRowWrite.Finished, afterSourceRowWrite(written = true))
    }

    @Test
    fun `T1 a track with its final name is finalized`() {
        for (taskGone in listOf(false, true)) {
            assertEquals(
                TrackFinalize.AlreadyFinal,
                trackFinalize(facts(partial = false), taskGone, partialHasBytes = false),
            )
        }
    }

    @Test
    fun `T2 a track renamed earlier is recorded, with or without its task`() {
        for (taskGone in listOf(false, true)) {
            assertEquals(
                TrackFinalize.RecordRename,
                trackFinalize(facts(renamed = true), taskGone, partialHasBytes = false),
            )
        }
    }

    @Test
    fun `T3 a track whose transfer has not finished is not finalized`() {
        assertEquals(
            TrackFinalize.NotFinished,
            trackFinalize(facts(), taskGone = false, partialHasBytes = true),
        )
    }

    @Test
    fun `T4 a track whose transfer finished is renamed`() {
        assertEquals(
            TrackFinalize.Rename,
            trackFinalize(facts(done = true), taskGone = false, partialHasBytes = false),
        )
    }

    @Test
    fun `T5 a track the engine no longer knows is renamed when its file has bytes`() {
        assertEquals(
            TrackFinalize.Rename,
            trackFinalize(facts(), taskGone = true, partialHasBytes = true),
        )
    }

    @Test
    fun `T6 a track the engine no longer knows, with an empty or no file, is not finalized`() {
        for (done in listOf(false, true)) {
            assertEquals(
                TrackFinalize.NotFinished,
                trackFinalize(facts(done = done), taskGone = true, partialHasBytes = false),
            )
        }
    }

    @Test
    fun `T7 a failed rename of a track with its task drops its row`() {
        assertEquals(
            AfterTrackRename.Failed(dropRow = true),
            afterTrackRename(renamed = false, taskGone = false),
        )
    }

    @Test
    fun `T8 a failed rename of a track the engine no longer knows keeps its row`() {
        assertEquals(
            AfterTrackRename.Failed(dropRow = false),
            afterTrackRename(renamed = false, taskGone = true),
        )
    }

    @Test
    fun `T9 a renamed track gets its final path and loses its engine task`() {
        for (taskGone in listOf(false, true)) {
            assertEquals(AfterTrackRename.Finished, afterTrackRename(renamed = true, taskGone))
        }
    }
}
