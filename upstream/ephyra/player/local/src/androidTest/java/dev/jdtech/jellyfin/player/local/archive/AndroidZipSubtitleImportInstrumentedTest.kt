package dev.jdtech.jellyfin.player.local.archive

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Actual app context and real ContentResolver; synthetic archives only. */
@RunWith(AndroidJUnit4::class)
class AndroidZipSubtitleImportInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val importer = AndroidZipSubtitleImport(context)
    private val root = context.cacheDir.resolve("erkvision-manual-zip-v1")

    private fun bytes(): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { out ->
            listOf("episode1.srt" to FIRST, "episode2.srt" to SECOND).forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
        }
    }.toByteArray()

    private suspend fun withArchive(block: suspend (Uri) -> Unit) {
        check(Build.VERSION.SDK_INT >= 29)
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "erkvision-ci-${UUID.randomUUID()}.zip")
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/eRKVision-CI")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }))
        try {
            requireNotNull(resolver.openOutputStream(uri, "w")).use { it.write(bytes()) }
            assertEquals(1, resolver.update(uri, ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }, null, null))
            block(uri)
        } finally {
            assertEquals(1, resolver.delete(uri, null, null))
        }
    }

    private fun clean() {
        assertEquals(setOf("owner.lock"), root.list()?.toSet())
    }

    @Test
    fun actualContentUriExplicitSelectionAndCleanup() = runBlocking {
        withArchive { uri ->
            val value = requireNotNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) { choices ->
                assertEquals(listOf("episode1.srt", "episode2.srt"), choices.map { it.name })
                choices[1]
            })
            assertEquals(SECOND, value.text)
            assertEquals(1, value.cues)
            assertTrue(value.archiveSha256.matches(Regex("[0-9a-f]{64}")))
            clean()
        }
    }

    @Test
    fun actualContentUriDismissedSelectionAndRetry() = runBlocking {
        withArchive { uri ->
            assertNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) { null })
            clean()
            val result = requireNotNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) { it[0] })
            assertEquals(FIRST, result.text)
            clean()
        }
    }

    @Test
    fun actualCancellationWhileSelectingReleasesOwner() = runBlocking {
        withArchive { uri ->
            val entered = CompletableDeferred<Unit>()
            val pending = async {
                importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) {
                    entered.complete(Unit)
                    awaitCancellation()
                }
            }
            try {
                withTimeout(10_000) { entered.await() }
            } finally {
                pending.cancelAndJoin()
            }
            assertTrue(pending.isCancelled)
            clean()
            val result = requireNotNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) { it[1] })
            assertEquals(SECOND, result.text)
            clean()
        }
    }

    @Test
    fun rejectsNonContentUriBeforeSelection() = runBlocking {
        var selected = false
        try {
            importer.read(Uri.parse("file:///not-a-user-file.zip"), ManualZipSubtitleSession.Encoding.AUTO, 0) {
                selected = true
                it[0]
            }
            throw AssertionError("non-content URI accepted")
        } catch (_: IllegalArgumentException) {
            assertFalse(selected)
        }
    }

    private companion object {
        const val FIRST = "1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n"
        const val SECOND = "1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n"
    }
}
