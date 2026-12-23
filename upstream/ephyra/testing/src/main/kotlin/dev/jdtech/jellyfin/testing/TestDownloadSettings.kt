package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.application.downloads.port.DownloadSettings
import dev.jdtech.jellyfin.application.server.port.CurrentServerId
import dev.jdtech.jellyfin.domain.common.model.ServerId

/** The download settings of the tests, with the defaults of the app's preferences. */
class TestDownloadSettings(
    override var maxConcurrentDownloads: Int = 2,
    override var downloadStorageIndex: String? = null,
    override var downloadTranscodeDolbyVision: Boolean = true,
    override var downloadOverMobileData: Boolean = false,
    override var downloadWhenRoaming: Boolean = false,
    override var smartDownloads: Boolean = false,
    override var smartDownloadsSince: Long = 0L,
    override var smartDownloadsKeepReady: Int = 3,
) : DownloadSettings

/** The current server of the tests: none until a test sets one. */
class TestCurrentServerId(var id: ServerId? = null) : CurrentServerId {
    override fun get(): ServerId? = id
}
