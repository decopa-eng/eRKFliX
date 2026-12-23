package dev.jdtech.jellyfin.domain.downloads.rule

/**
 * The percentage a transfer shows: 100 once it [succeeded], its share of [totalBytes] while it is
 * [running] with a known size, else -1 (not known). `DownloaderImpl` reports it for each engine
 * task (ADR 0003 step 8).
 */
fun transferPercent(
    succeeded: Boolean,
    running: Boolean,
    bytesDownloaded: Long,
    totalBytes: Long,
): Int =
    when {
        succeeded -> 100
        running && totalBytes > 0 -> bytesDownloaded.times(100).div(totalBytes).toInt()
        else -> -1
    }
