package dev.jdtech.jellyfin.application.downloads.port

/** What the download engine does with one download, as [Downloader.Progress] reports it. */
enum class EngineStatus {
    /** Accepted, not transferring yet. */
    PENDING,

    /** Transferring. */
    RUNNING,

    /** Stopped for a network the settings forbid; it goes on by itself. */
    PAUSED,

    /** All of it is written. */
    SUCCEEDED,

    /** Given up, or the engine has no task for the id. */
    FAILED,
}
