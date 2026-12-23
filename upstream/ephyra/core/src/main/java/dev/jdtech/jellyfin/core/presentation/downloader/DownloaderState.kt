package dev.jdtech.jellyfin.core.presentation.downloader

import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import dev.jdtech.jellyfin.models.UiText

/**
 * What the item page shows of the item's download: the view of its stage (#970, ADR 0003 step 7),
 * null when the queue does not hold it.
 */
data class DownloaderState(
    val stage: DownloadStageView? = null,
    val progress: Float = 0f,
    val errorText: UiText? = null,
) {
    /** The card shows: everything but a finished download. */
    val isDownloading: Boolean
        get() = stage != null && stage != DownloadStageView.FINISHED
}
