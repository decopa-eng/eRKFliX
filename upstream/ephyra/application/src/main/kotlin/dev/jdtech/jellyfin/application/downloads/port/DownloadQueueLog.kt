package dev.jdtech.jellyfin.application.downloads.port

/**
 * What the download queue writes to the log (#970, ADR 0003 step 6). `application` has no logger
 * (R19); `downloads` passes one that writes to Timber, at the levels the queue used before it moved
 * here. ADR 0003's Q5 asks for one log port for `application`; until it exists, the queue has this
 * one, with the three levels it uses.
 */
interface DownloadQueueLog {
    fun info(message: String)

    fun warn(error: Throwable?, message: String)

    fun error(error: Throwable?, message: String)

    companion object {
        val NONE =
            object : DownloadQueueLog {
                override fun info(message: String) = Unit

                override fun warn(error: Throwable?, message: String) = Unit

                override fun error(error: Throwable?, message: String) = Unit
            }
    }
}
