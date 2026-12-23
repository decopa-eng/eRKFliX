package dev.jdtech.jellyfin.domain.downloads.model

/**
 * What the queue does after a transition, in the order given. The machine names the work; the
 * queue, the downloader and the engine do it. Publishing the new stage is not an effect, nor is
 * starting the pump: the queue starts it after every call from outside, as today, and it runs while
 * a stage [is work][DownloadStage.isWork].
 */
sealed interface DownloadEffect {
    /** Write the download's `pending_downloads` row, so a restart queues it again. */
    data object SavePendingRow : DownloadEffect

    /** Delete the download's `pending_downloads` row (#1002). */
    data object DeletePendingRow : DownloadEffect

    /** The user took over a download Smart Downloads queued: clear the mark on its rows. */
    data object ClearSmartQueued : DownloadEffect

    /**
     * Ask the downloader to set up attempt [attemptId], and report it as `Started` or
     * `StartFailed`.
     */
    data class CallDownloader(val attemptId: Long) : DownloadEffect

    /**
     * Cancel [downloadId], a start that belongs to no live attempt: its engine task and its source.
     */
    data class CancelDownload(val downloadId: Long) : DownloadEffect

    /**
     * Cancel everything unfinished of a removed download: [downloadId], if it had one, and every
     * download id on its partial source rows (#426), each with its engine task and its source.
     */
    data class CancelUnfinished(val downloadId: Long?) : DownloadEffect

    /**
     * Rename the file of [downloadId] and write its rows, and report `Finalized` or
     * `FinalizeFailed`.
     */
    data class Finalize(val downloadId: Long) : DownloadEffect

    /** Show the notice of a download that failed and stays failed. */
    data object NotifyFailure : DownloadEffect

    /** Tell the screens the downloads changed (#251). */
    data object PublishDataChange : DownloadEffect
}
