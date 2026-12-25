package dev.jdtech.jellyfin.player.local.archive

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.function.BooleanSupplier
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Actual API28 app-context compatibility, not an external SAF grant test. */
@RunWith(AndroidJUnit4::class)
class Api28ArchiveCompatibilityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val importer = AndroidZipSubtitleImport(context)
    private val fixture = File(context.cacheDir, Api28ArchiveFixtureProvider.FILE_NAME)
    private val uri = Api28ArchiveFixtureProvider.FIXTURE
    private val stage = File(context.cacheDir, "erkvision-manual-zip-v1")

    private fun verifyEnvironment() {
        assertEquals(28, Build.VERSION.SDK_INT)
        assertEquals("dev.jdtech.jellyfin.player.local.test", context.packageName)
        val info = requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!, 0))
        assertEquals(context.packageName, info.packageName)
        assertFalse(info.exported)
        assertFalse(fixture.exists())
    }

    private fun writeFixture() {
        ZipOutputStream(fixture.outputStream()).use { out ->
            listOf("episode1.srt" to FIRST, "episode2.srt" to SECOND).forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
        }
    }

    private fun clean() = assertEquals(setOf("owner.lock"), stage.list()?.toSet())

    @Test
    fun api28PrivateProviderSelectionAndSidecar() = runBlocking {
        verifyEnvironment()
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "api28-playback-ci-",
            PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)).toFile()
        try {
            writeFixture()
            val value = requireNotNull(importer.prepare(uri, root, ManualZipSubtitleSession.Encoding.AUTO,
                2000, BooleanSupplier { true }) { choices ->
                assertEquals(listOf("episode1.srt", "episode2.srt"), choices.map { it.name })
                choices[1]
            })
            val output = File(requireNotNull(value.uri.path))
            assertEquals("application/x-subrip", value.mimeType)
            assertEquals(root.canonicalFile, output.canonicalFile.parentFile)
            assertEquals(SECOND, output.readText())
            assertEquals(PrivateArchiveStage.FILE, Files.getPosixFilePermissions(output.toPath()))
            assertEquals(1, root.list()?.size)
            clean()
        } finally {
            assertTrue(fixture.delete())
            assertTrue(root.deleteRecursively())
        }
    }

    @Test
    fun api28UnavailableSourceFailsWithoutSelectionThenRecovers() = runBlocking {
        verifyEnvironment()
        var selected = false
        try {
            importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) {
                selected = true
                it[0]
            }
            fail("Unavailable source accepted")
        } catch (_: FileNotFoundException) {
            assertFalse(selected)
        }
        assertTrue(stage.list()?.all { it == "owner.lock" } == true)
        try {
            writeFixture()
            val value = requireNotNull(importer.read(uri, ManualZipSubtitleSession.Encoding.AUTO, 2000) { it[0] })
            assertEquals(FIRST, value.text)
            clean()
        } finally {
            assertTrue(fixture.delete())
        }
    }

    private companion object {
        const val FIRST = "1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n"
        const val SECOND = "1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n"
    }
}
