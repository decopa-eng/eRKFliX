package dev.jdtech.jellyfin.presentation.film.components

import androidx.annotation.StringRes
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView

/**
 * CE (#558): the words for a download's stage, the same in the Downloads row and on the item page,
 * but for a queued download: the row says "Waiting…", the item page "Pending…". A paused download
 * is always waiting for the network: no connection, or a metered or roaming one the download may
 * not use. Null for no download.
 */
@StringRes
internal fun downloadStageTextRes(stage: DownloadStageView?, onItemPage: Boolean = false): Int? =
    when (stage) {
        DownloadStageView.QUEUED ->
            if (onItemPage) CoreR.string.download_pending else CoreR.string.download_queued
        DownloadStageView.RUNNING -> CoreR.string.download_downloading
        DownloadStageView.WAITING_FOR_NETWORK,
        DownloadStageView.PAUSED -> CoreR.string.download_waiting_for_network
        DownloadStageView.FINISHED -> CoreR.string.download_completed
        DownloadStageView.FAILED -> CoreR.string.download_failed
        null -> null
    }
