package dev.jdtech.jellyfin.player.local.archive

import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import java.io.IOException

/**
 * F_GETFL is public in android.system.Os only since API 30.
 * API 28/29 use the stable NDK libc call. No hidden API, descriptor reopen,
 * mutation, or fallback that skips access-mode validation.
 */
internal object ZipDescriptorAccess {
    fun flags(fd: ParcelFileDescriptor): Int =
        if (Build.VERSION.SDK_INT >= 30) Platform30.flags(fd) else nativeFlags(fd)

    internal fun nativeFlags(fd: ParcelFileDescriptor): Int {
        val result = Native.getFlags(fd.fd)
        if (result < 0) throw IOException("Descriptor flags unavailable")
        return result
    }

    @RequiresApi(30)
    private object Platform30 {
        fun flags(fd: ParcelFileDescriptor): Int =
            Os.fcntlInt(fd.fileDescriptor, OsConstants.F_GETFL, 0)
    }

    @Keep
    private object Native {
        init { System.loadLibrary("erkvision_zip_fd") }
        @Keep external fun getFlags(fd: Int): Int
    }
}
