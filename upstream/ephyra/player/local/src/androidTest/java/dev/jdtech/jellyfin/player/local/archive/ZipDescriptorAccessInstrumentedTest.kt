package dev.jdtech.jellyfin.player.local.archive

import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ZipDescriptorAccessInstrumentedTest {
    private fun checkMode(fd: ParcelFileDescriptor, expected: Int) {
        val flags = ZipDescriptorAccess.flags(fd)
        assertEquals(expected, flags and OsConstants.O_ACCMODE)
        assertEquals(flags, ZipDescriptorAccess.nativeFlags(fd))
    }

    @Test fun exactAccessModesAndNativeParity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("zip-fd-ci-", ".private", context.cacheDir)
        try {
            for ((mode, expected) in listOf(
                ParcelFileDescriptor.MODE_READ_ONLY to OsConstants.O_RDONLY,
                ParcelFileDescriptor.MODE_WRITE_ONLY to OsConstants.O_WRONLY,
                ParcelFileDescriptor.MODE_READ_WRITE to OsConstants.O_RDWR
            )) {
                ParcelFileDescriptor.open(file,mode).use { checkMode(it,expected) }
            }
            val pipe = ParcelFileDescriptor.createPipe()
            pipe[0].use { read -> pipe[1].use { write ->
                checkMode(read,OsConstants.O_RDONLY)
                checkMode(write,OsConstants.O_WRONLY)
            } }
        } finally { check(file.delete()) }
    }
}
