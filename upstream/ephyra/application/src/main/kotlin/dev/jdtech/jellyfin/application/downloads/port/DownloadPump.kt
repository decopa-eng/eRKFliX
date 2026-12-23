package dev.jdtech.jellyfin.application.downloads.port

/**
 * What keeps the app alive while the download queue has work (#560; #970, ADR 0003 step 6). The
 * queue calls [start] each time its pump starts; the service then runs for as long as
 * `DownloadQueue.pumpActive` holds and stops itself after. `downloads` implements it over the
 * foreground service `DownloadPumpService`.
 */
fun interface DownloadPump {
    fun start()
}
