package dev.jdtech.jellyfin.application.device.port

import java.io.File

/**
 * #969: the storage the downloads use, for the space bar of the Downloads screen. The adapter in
 * `device` asks Android.
 */
interface StorageVolumes {
    /**
     * The app's folder on the external storage at [index] when that one is mounted, else on the
     * first one; null when the device has none.
     */
    fun downloadVolume(index: Int): StorageVolume?

    /** The app's internal files folder, which holds the trickplay tiles and the images. */
    val internalFiles: File
}

/** A storage's folder for the app, and the space on that storage in bytes. */
data class StorageVolume(
    val folder: File,
    val removable: Boolean,
    val availableBytes: Long,
    val totalBytes: Long,
)
