package dev.jdtech.jellyfin.application.downloads.port

import dev.jdtech.jellyfin.domain.downloads.model.DownloadFailure

/**
 * The words the download queue shows for a failure (#970, ADR 0003 step 6). The queue knows the
 * reason; the words, and the sizes of "not enough storage" formatted for the user, are made in
 * `downloads` from Android's resources (`DownloadTexts.failureText`).
 */
fun interface DownloadQueueTexts {
    fun failureText(reason: DownloadFailure): DownloadText
}
