package dev.jdtech.jellyfin.player.local

import android.app.Application
import android.content.pm.ApplicationInfo
import dev.jdtech.jellyfin.domain.catalog.model.Segment
import dev.jdtech.jellyfin.player.local.domain.DebugSegments
import java.io.File
import javax.inject.Inject

/**
 * #969: what the local player and Cast read of the app and the device: the build, the screen's
 * density and the app's files. Their view models take this instead of a `Context`.
 */
interface PlayerDevice {
    /** Whether this is a debuggable build. */
    val isDebuggable: Boolean

    /** The screen's density: pixels per dp. */
    val displayDensity: Float

    /** The app's internal files folder, which holds the images of downloads. */
    val internalFiles: File

    /** The fake media segments of a debuggable build (#271), or null to use the server's. */
    fun debugSegments(): List<Segment>?
}

/** [PlayerDevice] over the application. */
class AndroidPlayerDevice @Inject constructor(private val application: Application) : PlayerDevice {
    override val isDebuggable: Boolean
        get() = application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    override val displayDensity: Float
        get() = application.resources.displayMetrics.density

    override val internalFiles: File
        get() = application.filesDir

    override fun debugSegments(): List<Segment>? = DebugSegments.read(application)
}
