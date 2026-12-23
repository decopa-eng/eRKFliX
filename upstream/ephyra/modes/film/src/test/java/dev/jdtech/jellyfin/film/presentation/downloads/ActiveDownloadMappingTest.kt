package dev.jdtech.jellyfin.film.presentation.downloads

import dev.jdtech.jellyfin.application.downloads.port.DownloadEntry
import dev.jdtech.jellyfin.application.downloads.port.DownloadProgress
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import dev.jdtech.jellyfin.models.UiText
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 7: a row on the Downloads tab carries its download's stage, its percentage,
 * its numbers and the words of a failure, as it did when the view model read the entry state.
 */
class ActiveDownloadMappingTest {
    @Test
    fun `every stage gives its row`() {
        for (stage in DownloadStageView.entries) {
            val failure =
                if (stage == DownloadStageView.FAILED) DownloadText.Dynamic("No space") else null
            val entry =
                DownloadEntry(
                    item = dummyEpisode,
                    stage = stage,
                    failure = failure,
                    downloadId = 7L,
                    progress = 40,
                    bytesDownloaded = 400L,
                    totalBytes = 1_000L,
                    totalBytesEstimated = true,
                    isTranscode = true,
                    bytesPerSecond = 50L,
                )

            assertEquals(
                ActiveDownload(
                    item = dummyEpisode,
                    progress = DownloadProgress(stage = stage, progress = 0.4f),
                    downloadId = 7L,
                    bytesDownloaded = 400L,
                    totalBytes = 1_000L,
                    totalBytesEstimated = true,
                    isTranscode = true,
                    bytesPerSecond = 30L,
                    errorText = failure?.let { UiText.DynamicString("No space") },
                ),
                entry.toActiveDownload(bytesPerSecond = 30L),
                "$stage",
            )
        }
    }

    @Test
    fun `a queued download shows no percentage`() {
        val row = DownloadEntry(dummyEpisode, DownloadStageView.QUEUED).toActiveDownload(0L)

        assertEquals(DownloadProgress(stage = DownloadStageView.QUEUED), row.progress)
        assertEquals(null, row.downloadId)
        assertEquals(null, row.errorText)
    }
}
