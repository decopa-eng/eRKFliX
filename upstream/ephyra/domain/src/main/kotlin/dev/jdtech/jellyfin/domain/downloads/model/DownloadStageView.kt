package dev.jdtech.jellyfin.domain.downloads.model

/**
 * A download's stage as the screens tell the stages apart (#970, ADR 0003 step 7): one value for
 * each thing a screen may show differently. It replaces the queue's old entry state and the two
 * `DownloadStatus` types the screens read before. A download that is not in the queue has no view
 * (null).
 *
 * Each screen still decides what a value looks like: the item page says "Pending…" for [QUEUED]
 * where the Downloads tab says "Waiting…", and a season's episode list shows [WAITING_FOR_NETWORK]
 * as queued.
 */
enum class DownloadStageView {
    /** Waits for a slot or its retry, or is being set up. */
    QUEUED,

    /** Queued, and held back because the device has no network (#530). */
    WAITING_FOR_NETWORK,

    /** The engine transfers, or the download is being finalized. */
    RUNNING,

    /** The engine stopped for a network the settings forbid. */
    PAUSED,

    /** Finished in this process. */
    FINISHED,

    /** Waits for the user's Retry, or for the server to answer again. */
    FAILED,
}

/**
 * The view of this stage. A finalizing download shows as running: no screen saw that stage before
 * step 7 either.
 */
val DownloadStage.view: DownloadStageView
    get() =
        when (this) {
            is DownloadStage.Queued ->
                if (waitingForNetwork) DownloadStageView.WAITING_FOR_NETWORK
                else DownloadStageView.QUEUED
            is DownloadStage.Running,
            is DownloadStage.Finalizing -> DownloadStageView.RUNNING
            is DownloadStage.Paused -> DownloadStageView.PAUSED
            is DownloadStage.Finished -> DownloadStageView.FINISHED
            is DownloadStage.Failed -> DownloadStageView.FAILED
        }

/**
 * Whether the queue still has work to do for a download with this view, as [DownloadStage.isWork].
 */
val DownloadStageView.isWork: Boolean
    get() = this != DownloadStageView.FINISHED && this != DownloadStageView.FAILED
