package dev.jdtech.jellyfin.player.local.archive

import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Actual OS cross-UID document URI grant/revoke, not a same-UID fixture or a persistable-picker grant. */
@RunWith(AndroidJUnit4::class)
class ExternalDocumentGrantInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val importer = AndroidZipSubtitleImport(context)
    private val uri = DocumentsContract.buildDocumentUri("dev.decopa.erkvision.fixture.documents", "fixture.zip")
    private val stage = File(context.cacheDir, "erkvision-manual-zip-v1")
    private fun change(grant: Boolean) {
        val action = if (grant) "GRANT" else "REVOKE"
        val command = "am broadcast --receiver-foreground -n dev.decopa.erkvision.fixture/.GrantControlReceiver -a dev.decopa.erkvision.fixture.$action"
        val result = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)
        ).bufferedReader().use { it.readText() }
        assertTrue("Fixture grant command failed", result.contains("Broadcast completed: result=1"))
    }
    private fun granted() = context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
        Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
    private suspend fun denied() {
        assertFalse(granted())
        var chose = false
        try {
            importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) {
                chose = true
                it.single()
            }
            fail("Revoked document accepted")
        } catch (_: SecurityException) { }
          catch (_: FileNotFoundException) { }
        assertFalse(chose)
        assertTrue(stage.list()?.all { it == "owner.lock" } == true)
    }
    private suspend fun accepted() {
        assertTrue("OS did not grant read access to the test UID",granted())
        val info = requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!, 0))
        assertEquals("dev.decopa.erkvision.fixture", info.packageName)
        assertNotEquals(Process.myUid(), info.applicationInfo.uid)
        val subtitle = requireNotNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) {
            assertEquals(listOf("episode2.srt"), it.map { choice -> choice.name })
            it.single()
        })
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n", subtitle.text)
        assertEquals(setOf("owner.lock"), stage.list()?.toSet())
    }
    @Test fun externalGrantRevocationAndFreshRetry() = runBlocking {
        assertEquals("dev.jdtech.jellyfin.player.local.test", context.packageName)
        change(false)
        try {
            denied()
            change(true)
            accepted()
            // A previously granted, already-open descriptor is separate from
            // future opens. Revoking the URI is not a cancellation of that FD.
            requireNotNull(context.contentResolver.openFileDescriptor(uri, "r")).let { fd ->
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { old ->
                    change(false)
                    denied()
                    assertEquals(0x50, old.read()) // Existing read-only ZIP descriptor.
                    assertEquals(0x4b, old.read())
                }
            }
            change(true)
            accepted()
        } finally {
            change(false)
        }
        assertFalse(granted())
    }
}
