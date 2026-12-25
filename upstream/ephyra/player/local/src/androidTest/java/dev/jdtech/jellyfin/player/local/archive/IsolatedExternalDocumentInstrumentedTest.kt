package dev.jdtech.jellyfin.player.local.archive

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.function.BooleanSupplier
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Actual independent provider and isolated prepare route, never the legacy read helper. */
@RunWith(AndroidJUnit4::class)
class IsolatedExternalDocumentInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val importer = AndroidZipSubtitleImport(context)
    private val uri = DocumentsContract.buildDocumentUri("dev.decopa.erkvision.fixture.documents","fixture.zip")
    private val slow = DocumentsContract.buildDocumentUri("dev.decopa.erkvision.fixture.documents","slow.zip")
    private val stage = File(context.cacheDir,"erkvision-manual-zip-v1")

    private fun change(grant: Boolean) {
        val action = if(grant) "GRANT" else "REVOKE"
        val command = "am broadcast --receiver-foreground -n dev.decopa.erkvision.fixture/.GrantControlReceiver -a dev.decopa.erkvision.fixture.$action"
        val result = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        assertTrue(result.contains("Broadcast completed: result=1"))
    }

    private fun granted(value: Uri) = context.checkUriPermission(value,Process.myPid(),Process.myUid(),
        Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED

    private suspend fun withRoot(block: suspend (File)->Unit) {
        val root=Files.createTempDirectory(context.cacheDir.toPath(),"isolated-external-ci-",
            PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)).toFile()
        val original=root.resolve("original.srt")
        original.writeText("original preserved")
        change(false)
        try { block(root) } finally { change(false) }
        assertEquals("original preserved",original.readText())
        assertTrue(root.deleteRecursively())
    }
    private fun clean(root: File) {
        assertEquals(setOf("owner.lock"),stage.list()?.toSet())
        assertEquals(setOf("original.srt"),root.list()?.toSet())
    }
    private suspend fun accepted(root: File) {
        assertTrue(granted(uri))
        val result=requireNotNull(importer.prepare(uri,root,ManualZipSubtitleSession.Encoding.AUTO,2000,
            BooleanSupplier{true}) { choices ->
            assertEquals(listOf("episode2.srt"),choices.map{it.name})
            choices.single()
        })
        val output=File(requireNotNull(result.uri.path))
        assertEquals("application/x-subrip",result.mimeType)
        assertEquals(root.canonicalFile,output.canonicalFile.parentFile)
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n",output.readText())
        assertEquals(PrivateArchiveStage.FILE,Files.getPosixFilePermissions(output.toPath()))
        assertTrue(output.delete())
        clean(root)
    }
    private suspend fun denied(root: File) {
        assertFalse(granted(uri))
        var selected=false
        try {
            importer.prepare(uri,root,ManualZipSubtitleSession.Encoding.AUTO,2000,BooleanSupplier{true}){
                selected=true
                it.single()
            }
            fail("No grant but document accepted")
        }catch(_: SecurityException){}catch(_: FileNotFoundException){}
        assertFalse(selected)
        clean(root)
    }
    @Test fun isolatedPrepareExternalGrantRevokeRetry(): Unit=runBlocking {
        withRoot { root ->
            denied(root)
            change(true)
            val info=requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!,0))
            assertNotEquals(Process.myUid(),info.applicationInfo.uid)
            accepted(root)
            change(false)
            denied(root)
            change(true)
            accepted(root)
        }
    }

    @Test fun slowProviderOpenTimesOutRejectsConcurrentAcquisitionAndRecovers(): Unit=runBlocking {
        withRoot { root ->
            change(true)
            assertTrue(granted(uri)&&granted(slow))
            var selected=false
            val begin=SystemClock.elapsedRealtime()
            try {
                importer.prepare(slow,root,ManualZipSubtitleSession.Encoding.AUTO,2000,BooleanSupplier{true}){
                    selected=true
                    it.single()
                }
                fail("Delayed provider unexpectedly accepted")
            }catch(e: IOException){
                assertEquals("Document acquisition timed out",e.message)
            }
            val elapsed=SystemClock.elapsedRealtime()-begin
            assertTrue("Expected bounded caller wait: $elapsed ms",elapsed in 4000..8500)
            assertFalse(selected)
            clean(root)
            try {
                accepted(root)
                fail("New acquisition admitted before slow open returned")
            }catch(e: IOException){
                assertEquals("Document acquisition busy",e.message)
            }
            clean(root)
            // Wait only for the bounded test fixture. Production callers
            // never wait indefinitely for the previous provider open.
            withTimeout(18_000L) {
                while(true) {
                    try {
                        accepted(root)
                        break
                    }catch(e: IOException){
                        if(e.message!="Document acquisition busy")throw e
                        delay(250)
                    }
                }
            }
            clean(root)
        }
    }
}
