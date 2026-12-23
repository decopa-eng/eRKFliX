package dev.jdtech.jellyfin.application.downloads.port

import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView

/**
 * What a list shows of one download: the view of its stage (#970, ADR 0003 step 7), null when it is
 * not downloaded or queued, and its progress from 0 to 1.
 */
data class DownloadProgress(val stage: DownloadStageView? = null, val progress: Float = 0f)
