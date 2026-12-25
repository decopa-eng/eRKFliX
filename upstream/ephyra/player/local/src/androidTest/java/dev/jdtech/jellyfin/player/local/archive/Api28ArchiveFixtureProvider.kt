package dev.jdtech.jellyfin.player.local.archive

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/** Instrumentation-only, same-UID provider for one synthetic read-only ZIP. */
class Api28ArchiveFixtureProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri != FIXTURE || mode != "r") throw FileNotFoundException("Synthetic fixture only")
        val file = File(requireNotNull(context).cacheDir, FILE_NAME)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(uri: Uri): String? = if (uri == FIXTURE) "application/zip" else null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    companion object {
        const val FILE_NAME = "api28-archive-ci-fixture.zip"
        val FIXTURE: Uri = Uri.parse("content://dev.jdtech.jellyfin.player.local.test.archivefixture/fixture.zip")
    }
}
