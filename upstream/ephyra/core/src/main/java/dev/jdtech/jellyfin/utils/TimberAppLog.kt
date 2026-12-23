package dev.jdtech.jellyfin.utils

import dev.jdtech.jellyfin.application.log.port.AppLog
import timber.log.Timber

/**
 * The log port of `application` in Timber (ADR 0003, Q5), under [tag]: the tag `DebugTree` gave the
 * same lines in debug builds before their code moved to `application` (it names the caller's class
 * or file).
 */
class TimberAppLog(private val tag: String) : AppLog {
    override fun debug(message: String) {
        Timber.tag(tag).d(message)
    }

    override fun warn(error: Throwable?, message: String) {
        Timber.tag(tag).w(error, message)
    }

    override fun error(error: Throwable, message: String?) {
        if (message == null) Timber.tag(tag).e(error) else Timber.tag(tag).e(error, message)
    }
}

/** #966: the repository's log. */
val TimberRepositoryLog: AppLog = TimberAppLog("MediaRepositoryImpl")

/** #899: the stored-copy fallbacks of `application` (`serverOrStored`), for the screens. */
val TimberFallbackLog: AppLog = TimberAppLog("StoredFallbackKt")
