package dev.jdtech.jellyfin.player.local.archive

import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.IOException

/** Preserve exact F_GETFL/O_ACCMODE validation on API28/29 without hidden APIs. */
internal object ArchiveDescriptorFlags {
    fun get(descriptor: ParcelFileDescriptor): Int {
        val flags = if (Build.VERSION.SDK_INT >= 30) {
            Os.fcntlInt(descriptor.fileDescriptor, OsConstants.F_GETFL, 0)
        } else {
            Legacy.flags(descriptor.fd)
        }
        if (flags < 0) throw IOException("Descriptor flags unavailable")
        return flags
    }

    private object Legacy {
        init { System.loadLibrary("erkvision_archive_fd") }
        @JvmStatic external fun flags(fd: Int): Int
    }
}
