package dev.jdtech.jellyfin.application.log.port

/**
 * Where `application` writes its log (ADR 0003, Q5): one port for every class here. The module has
 * no logger (it is pure Kotlin); the app passes one that writes to Timber (`TimberAppLog` in
 * `core`), under the tag the lines had before the code moved here. It was `RepositoryLog` (#966)
 * and `FallbackLog` (#899) until step 13 of #970, which also gave it to the playback reports.
 */
interface AppLog {
    fun debug(message: String)

    fun warn(error: Throwable?, message: String)

    fun error(error: Throwable, message: String? = null)

    companion object {
        val NONE =
            object : AppLog {
                override fun debug(message: String) = Unit

                override fun warn(error: Throwable?, message: String) = Unit

                override fun error(error: Throwable, message: String?) = Unit
            }
    }
}
