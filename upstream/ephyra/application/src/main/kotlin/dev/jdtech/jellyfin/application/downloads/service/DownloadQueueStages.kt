package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.downloads.port.DownloadEntry
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.domain.downloads.model.Transfer
import dev.jdtech.jellyfin.domain.downloads.model.TransferProgress
import dev.jdtech.jellyfin.domain.downloads.model.view

/*
 * #970, ADR 0003: the queue decides through the download state machine of `domain` (step 3), and
 * since step 7 it stores each download's stage. An entry is the stage with what the stage does not
 * hold: the item, the words of a failure, the partial download a queued entry resumes, and the
 * numbers the screens show. The screens read the view of the stage (`DownloadEntry`).
 */

/** The transfer of this stage, or null for a queued download or one that failed to start. */
internal val DownloadStage.transferOrNull: Transfer?
    get() =
        when (this) {
            is DownloadStage.Queued -> null
            is DownloadStage.Running -> transfer
            is DownloadStage.Paused -> transfer
            is DownloadStage.Finalizing -> transfer
            is DownloadStage.Finished -> transfer
            is DownloadStage.Failed -> transfer
        }

/**
 * The entry that holds the stage, after an event. What the stage does not hold is kept from
 * [previous], the entry before the event, or is a new entry's default when there was none (a
 * download queued, restored or re-attached afresh, for [item]).
 *
 * The numbers the screens show (progress, bytes, speed) come from the stage only when the engine
 * reported them ([fromEngine], the poll). Otherwise they are kept, as the queue kept them before
 * step 3: a download queued again keeps its byte counts and shows no percentage or speed, and the
 * screens show bytes only while it downloads, where the next poll replaces them. [failure] is the
 * words of a Failed stage.
 */
internal fun DownloadStage.toEntry(
    item: Item,
    previous: DownloadQueue.Entry?,
    failure: DownloadText? = null,
    fromEngine: Boolean = false,
): DownloadQueue.Entry {
    val base = previous ?: DownloadQueue.Entry(item = item, stage = this)
    val reported = transferOrNull?.progress?.takeIf { fromEngine }
    val shown =
        when {
            this is DownloadStage.Queued -> base.copy(progress = 0, bytesPerSecond = 0L)
            reported != null -> base.withNumbers(reported)
            else -> base
        }
    return shown.copy(
        stage = this,
        failure = failure.takeIf { this is DownloadStage.Failed },
        // #1109: a retry resumes the partial the entry was writing.
        resumeDownloadId =
            if (this is DownloadStage.Queued) {
                base.downloadId ?: base.resumeDownloadId
            } else {
                base.resumeDownloadId
            },
        isTranscode =
            when (this) {
                is DownloadStage.Running -> transfer.isTranscode
                is DownloadStage.Paused -> transfer.isTranscode
                is DownloadStage.Finalizing -> transfer.isTranscode
                else -> base.isTranscode
            },
    )
}

private fun DownloadQueue.Entry.withNumbers(progress: TransferProgress): DownloadQueue.Entry =
    copy(
        progress = progress.percent,
        bytesDownloaded = progress.bytesDownloaded,
        totalBytes = progress.totalBytes,
        totalBytesEstimated = progress.totalBytesEstimated,
        bytesPerSecond = progress.bytesPerSecond,
    )

/** What the screens read of this entry: the view of its stage, its words and its numbers. */
internal fun DownloadQueue.Entry.toDownloadEntry(): DownloadEntry =
    DownloadEntry(
        item = item,
        stage = stage.view,
        failure = failure,
        downloadId = downloadId,
        progress = progress,
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        totalBytesEstimated = totalBytesEstimated,
        isTranscode = isTranscode,
        bytesPerSecond = bytesPerSecond,
    )
