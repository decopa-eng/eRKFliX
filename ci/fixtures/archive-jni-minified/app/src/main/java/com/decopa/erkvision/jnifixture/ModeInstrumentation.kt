package com.decopa.erkvision.jnifixture

import android.app.Activity
import android.app.Instrumentation
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import dev.jdtech.jellyfin.player.local.archive.FixtureAccess
import java.io.File

/** Disposable self-instrumentation of a minified fixture, never the product app. */
class ModeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun mode(fd: ParcelFileDescriptor, expected: Int) {
        check(FixtureAccess.flags(fd) and OsConstants.O_ACCMODE == expected)
    }

    override fun onStart() {
        val result = runCatching {
            check(Build.VERSION.SDK_INT == 29)
            val file = File.createTempFile("archive-jni-", ".fixture", targetContext.cacheDir)
            try {
                for ((access, expected) in listOf(
                    ParcelFileDescriptor.MODE_READ_ONLY to OsConstants.O_RDONLY,
                    ParcelFileDescriptor.MODE_WRITE_ONLY to OsConstants.O_WRONLY,
                    ParcelFileDescriptor.MODE_READ_WRITE to OsConstants.O_RDWR,
                )) {
                    ParcelFileDescriptor.open(file, access).use { mode(it, expected) }
                }
                val pipe = ParcelFileDescriptor.createPipe()
                pipe[0].use { read -> pipe[1].use { write ->
                    mode(read, OsConstants.O_RDONLY)
                    mode(write, OsConstants.O_WRONLY)
                } }
            } finally { check(file.delete()) }
        }
        if (result.isSuccess) {
            finish(Activity.RESULT_OK, Bundle().apply {
                putString("fixture", "PASS_MINIFIED_JNI_API29_MODES_5")
            })
        } else {
            finish(Activity.RESULT_CANCELED, Bundle().apply {
                putString("fixture", "FAIL_MINIFIED_JNI_API29")
                putString("failureType", result.exceptionOrNull()!!.javaClass.name)
            })
        }
    }
}
