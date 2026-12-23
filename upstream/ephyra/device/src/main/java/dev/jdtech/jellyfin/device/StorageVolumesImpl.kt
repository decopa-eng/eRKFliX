package dev.jdtech.jellyfin.device

import android.app.Application
import android.os.Environment
import android.os.StatFs
import dev.jdtech.jellyfin.application.device.port.StorageVolume
import dev.jdtech.jellyfin.application.device.port.StorageVolumes
import java.io.File
import javax.inject.Inject

/**
 * [StorageVolumes] over the app's external files folders (#969). It was part of the Downloads
 * screen's view model in `modes/film`.
 */
class StorageVolumesImpl @Inject constructor(private val application: Application) :
    StorageVolumes {

    override fun downloadVolume(index: Int): StorageVolume? {
        val dirs = application.getExternalFilesDirs(null)
        val folder =
            dirs.getOrNull(index)?.takeIf {
                Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
            } ?: dirs.getOrNull(0)
        if (folder == null) return null
        val stats = StatFs(folder.path)
        return StorageVolume(
            folder = folder,
            removable = Environment.isExternalStorageRemovable(folder),
            availableBytes = stats.availableBytes,
            totalBytes = stats.totalBytes,
        )
    }

    override val internalFiles: File
        get() = application.filesDir
}
