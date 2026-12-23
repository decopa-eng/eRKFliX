package dev.jdtech.jellyfin.domain.downloads.rule

// The finalize of a finished transfer, in steps (ADR 0003 step 8): the rename of the `.download`
// file to its final name and the write of its row, for a video (#848) and for an external track
// (#573). `DownloaderImpl` reads the disk and the engine, asks each step what comes next, and does
// the file operations and the writes. Each result names what it does, in order.

/** What the disk and the engine say about one file to finalize, a video's or a track's. */
data class FinalizeFacts(
    /** The row's path still has the `.download` name. */
    val partial: Boolean,
    /**
     * The final name holds a file with bytes and the `.download` file is gone: an earlier finalize,
     * or a stop between the rename and the row's write (#848), renamed it already.
     */
    val renamedAlready: Boolean,
    /** The engine reports the transfer of the row's download id succeeded. */
    val transferSucceeded: Boolean,
)

/** The first step of a video's finalize. */
sealed interface SourceFinalize {
    /** The row has its final name: finalized, nothing to do. */
    data object AlreadyFinal : SourceFinalize

    /**
     * Renamed earlier: ensure the trickplay, mark the row downloaded, finalize the subtitles;
     * finalized. A failed write fails the finalize with its exception; nothing is renamed back.
     */
    data object RecordRename : SourceFinalize

    /** The engine has not finished: not finalized, nothing touched. */
    data object NotFinished : SourceFinalize

    /** Rename the file to its final name, then [afterSourceRename]. */
    data object Rename : SourceFinalize
}

fun sourceFinalize(facts: FinalizeFacts): SourceFinalize =
    when {
        !facts.partial -> SourceFinalize.AlreadyFinal
        facts.renamedAlready -> SourceFinalize.RecordRename
        !facts.transferSucceeded -> SourceFinalize.NotFinished
        else -> SourceFinalize.Rename
    }

/** A video's finalize after its rename. */
sealed interface AfterSourceRename {
    /**
     * The rename failed: not finalized. CE (#848): the finished `.download` file and its row stay,
     * as a failed transfer keeps its partial file; Retry resumes it, the server answers that the
     * file is complete, and it is finalized again.
     */
    data object KeepForRetry : AfterSourceRename

    /** Ensure the trickplay, then mark the row downloaded, then [afterSourceRowWrite]. */
    data object WriteRow : AfterSourceRename
}

fun afterSourceRename(renamed: Boolean): AfterSourceRename =
    if (renamed) AfterSourceRename.WriteRow else AfterSourceRename.KeepForRetry

/** A video's finalize after the write of its row. */
sealed interface AfterSourceRowWrite {
    /**
     * The write failed: the row still says `.download`, so the file goes back under that name and
     * the row and the disk agree for the retry, the removal and the sweep. Not finalized.
     */
    data object RenameBack : AfterSourceRowWrite

    /** Drop the finished task from the engine, then finalize the subtitles; finalized. */
    data object Finished : AfterSourceRowWrite
}

fun afterSourceRowWrite(written: Boolean): AfterSourceRowWrite =
    if (written) AfterSourceRowWrite.Finished else AfterSourceRowWrite.RenameBack

/** The first step of an external track's finalize. */
sealed interface TrackFinalize {
    /** The row has its final name: finalized, nothing to do. */
    data object AlreadyFinal : TrackFinalize

    /** Renamed earlier: write the final path to the row; finalized. */
    data object RecordRename : TrackFinalize

    /** Not done yet, or nothing to take: not finalized, nothing touched. */
    data object NotFinished : TrackFinalize

    /** Rename the file to its final name, then [afterTrackRename]. */
    data object Rename : TrackFinalize
}

/**
 * With [taskGone], the engine no longer knows the transfer (#573, the repair at a start): the file
 * is taken as it is when it has bytes ([partialHasBytes]), whatever the engine said.
 */
fun trackFinalize(
    facts: FinalizeFacts,
    taskGone: Boolean,
    partialHasBytes: Boolean,
): TrackFinalize =
    when {
        !facts.partial -> TrackFinalize.AlreadyFinal
        facts.renamedAlready -> TrackFinalize.RecordRename
        taskGone && !partialHasBytes -> TrackFinalize.NotFinished
        !taskGone && !facts.transferSucceeded -> TrackFinalize.NotFinished
        else -> TrackFinalize.Rename
    }

/** An external track's finalize after its rename. */
sealed interface AfterTrackRename {
    /**
     * The rename failed: not finalized. A track whose task the engine still knows loses its row
     * ([dropRow]); one the engine no longer knows keeps it, as it still points at a readable file.
     */
    data class Failed(val dropRow: Boolean) : AfterTrackRename

    /** Write the final path to the row, then drop the finished task from the engine; finalized. */
    data object Finished : AfterTrackRename
}

fun afterTrackRename(renamed: Boolean, taskGone: Boolean): AfterTrackRename =
    if (renamed) AfterTrackRename.Finished else AfterTrackRename.Failed(dropRow = !taskGone)
