package dev.jdtech.jellyfin.architecture

import com.lemonappdev.konsist.api.Konsist
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.tools.ToolProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Only the Jellyfin adapter may see the Jellyfin SDK
 * (docs/architecture/2-enforcement-and-tests.md, #733). The adapter is the module `server/jellyfin`
 * (#758), and only the apps depend on it (R7). R1 to R3 and R7 have no exceptions (#768). R4, about
 * Room rather than the SDK, allows the whole `data` module and none outside it (#899).
 *
 * Test sources of every module are out of scope.
 */
class SdkBoundaryTest {

    @Test
    fun `the rules see the production sources`() {
        val files = ProjectTree.productionKotlinFiles.size
        assertTrue(files >= MIN_PRODUCTION_FILES, "Only $files production Kotlin files found")
        val parsed = konsistScope.files.size
        assertTrue(parsed >= MIN_PRODUCTION_FILES, "Konsist parsed only $parsed files")
        assertTrue(ProjectTree.moduleBuildFiles.size >= 10, "Module build files not found")
        assertTrue("." in ProjectTree.moduleBuildFiles, "The root build file not found")
        assertTrue(
            sdkDependencyMarkers.size >= 2,
            "No SDK library found in ${ProjectTree.versionCatalog}",
        )
    }

    /**
     * eRKVISION's bounded ZIP/SRT implementation is a deliberately small, JDK-only island.
     * Other production Java outside the adapter remains forbidden. Unlike a path-only
     * exemption, the exact files must compile together with no application/SDK classpath.
     * R1, R2 and R4 also inspect their source. The existing Kotlin rules are unchanged.
     */
    @Test
    fun `production Java outside the adapter is the exact standalone archive island`() {
        val java = ProjectTree.productionJavaFiles.filterKeys { !ProjectTree.inJellyfinAdapter(it) }
        assertEquals(
            ARCHIVE_JAVA_FILES,
            java.keys,
            "Unreviewed production Java outside the adapter; keep Kotlin or explicitly extend the boundary.",
        )
        for ((path, file) in java) {
            val source = file.readText()
            assertTrue(
                source.lineSequence().any { it.trim() == "package $ARCHIVE_PACKAGE;" },
                "$path is not in the private archive package",
            )
            assertTrue(!javaNames(source, "java.util.UUID"), "$path names java.util.UUID (R10)")
            assertTrue(!javaNames(source, JELLYFIN_API), "$path names the SDK wrapper (R2)")
            assertTrue(!javaNames(source, SERVER_DAO), "$path names the Room DAO (R4)")
        }
        val (exit, diagnostics) = standaloneJavaCompile(java.values.toList())
        assertEquals(0, exit, "Archive island must compile on JDK 8 API alone, without app dependencies:\n$diagnostics")
    }

    @Test
    fun `standalone archive compiler and Java reference checks reject outside dependencies`() {
        val temporary = Files.createTempDirectory("erkvision-java-boundary-probe-").toFile()
        try {
            val probe = temporary.resolve("Probe.java")
            probe.writeText("final class Probe { java.util.zip.CRC32 crc = new java.util.zip.CRC32(); }")
            assertEquals(0, standaloneJavaCompile(listOf(probe)).first)
            probe.writeText("import org.jellyfin.sdk.Unknown; final class Probe { Unknown sdk; }")
            assertTrue(standaloneJavaCompile(listOf(probe)).first != 0)
            probe.writeText("final class Probe { dev.jdtech.jellyfin.api.JellyfinApi client; }")
            assertTrue(standaloneJavaCompile(listOf(probe)).first != 0)
            assertTrue(javaNames("import dev.jdtech.jellyfin.api.*; class Probe { JellyfinApi client; }", JELLYFIN_API))
            assertTrue(javaNames("class Probe { dev.jdtech.jellyfin.database . ServerDatabaseDao dao; }", SERVER_DAO))
            assertTrue(javaNames("import java.util.*; class Probe { UUID id; }", "java.util.UUID"))
            assertTrue(!javaNames("class Probe { int JellyfinApiCount; }", JELLYFIN_API))
        } finally {
            temporary.deleteRecursively()
        }
    }

    /**
     * R1. A text check: a type can be used by its full name without an import (`InfoText.kt`).
     * Comments do not count, as in R10 and R17.
     */
    @Test
    fun `R1 no production file outside the adapter mentions the SDK`() {
        val kotlinViolations =
            ProjectTree.productionKotlinFiles
                .filter { (path, file) ->
                    !ProjectTree.inJellyfinAdapter(path) &&
                        SDK_PACKAGE in UuidBoundaryTest.withoutComments(file.readText())
                }
                .keys
        // Conservative Java text check: comments also count. The exact island is
        // separately compiled without any SDK/application classpath.
        val javaViolations = ProjectTree.productionJavaFiles.filter { (path, file) ->
            !ProjectTree.inJellyfinAdapter(path) && SDK_PACKAGE in compactJava(file.readText())
        }.keys
        val violations = kotlinViolations + javaViolations
        assertNone(violations) {
            "$it mentions $SDK outside the Jellyfin adapter (${ProjectTree.JELLYFIN_ADAPTER_MODULE})." +
                " Map the type to one of ours ($TARGET_DOC)."
        }
    }

    /**
     * R2. Our own wrapper of the SDK client, which removing the SDK from a module does not stop.
     */
    @Test
    fun `R2 no production file outside the adapter imports JellyfinApi`() {
        assertNone(filesImporting(JELLYFIN_API, allowed = ProjectTree::inJellyfinAdapter)) {
            "$it imports $JELLYFIN_API outside the Jellyfin adapter " +
                "(${ProjectTree.JELLYFIN_ADAPTER_MODULE}). Use a port instead ($TARGET_DOC)."
        }
    }

    /**
     * R3. A module without the dependency cannot compile against an SDK type at all. A build file
     * declares it through any catalog alias of an SDK library or the Maven group itself, in any
     * configuration (`debugImplementation` too); the root build file (`.`) is read as well, since
     * it can add the dependency to every module. Exactly the adapter module declares it.
     */
    @Test
    fun `R3 only the Jellyfin adapter module declares the SDK dependency`() {
        val declaring =
            ProjectTree.moduleBuildFiles
                .filter { (_, file) ->
                    val text = file.readText()
                    sdkDependencyMarkers.any { it in text }
                }
                .keys
        assertNone(declaring - ProjectTree.JELLYFIN_ADAPTER_MODULE) {
            "${if (it == ".") "The root build file" else "$it/build.gradle.kts"} declares the " +
                "SDK ($SDK). Only ${ProjectTree.JELLYFIN_ADAPTER_MODULE} may depend on it: use a " +
                "port from domain instead ($TARGET_DOC)."
        }
        assertTrue(
            ProjectTree.JELLYFIN_ADAPTER_MODULE in declaring,
            "${ProjectTree.JELLYFIN_ADAPTER_MODULE}/build.gradle.kts does not declare the SDK, " +
                "so the check looks for the wrong text: $sdkDependencyMarkers",
        )
    }

    /**
     * R7 (#758). The apps are the composition root: no other module depends on the adapter module,
     * so no feature module reaches into it and an Emby adapter can sit next to it. No baseline.
     */
    @Test
    fun `R7 only the apps depend on the Jellyfin adapter module`() {
        val markers = adapterDependencyMarkers(ProjectTree.JELLYFIN_ADAPTER_MODULE)
        val dependents =
            ProjectTree.moduleBuildFiles
                .filter { (_, file) ->
                    val text = file.readText()
                    markers.any { it in text }
                }
                .keys
        val others = (dependents - APP_MODULES).sorted()
        assertTrue(
            others.isEmpty(),
            others.joinToString("\n") {
                "$it/build.gradle.kts depends on ${ProjectTree.JELLYFIN_ADAPTER_MODULE}. Only " +
                    "${APP_MODULES.sorted().joinToString(" and ")} may: use a port from domain " +
                    "instead (${TARGET_DOC})."
            },
        )
        assertTrue(
            APP_MODULES.all { it in dependents },
            "Not every app depends on ${ProjectTree.JELLYFIN_ADAPTER_MODULE}, so the check " +
                "looks for the wrong text: ${dependents.sorted()}",
        )
    }

    /**
     * R4. Room's server DAO stays inside `data`. No exceptions since #899 emptied its baseline: the
     * features use the store ports of `application` (the roles of the server and download
     * stores, #967, and `PendingUserDataStore`), and `data`'s own Hilt modules build Room.
     */
    @Test
    fun `R4 no production file outside data imports ServerDatabaseDao`() {
        assertNone(filesImporting(SERVER_DAO, allowed = ProjectTree::inDataModule)) {
            "$it imports $SERVER_DAO outside the data module. Use a store port of application " +
                "(StoredServers, StoredUsers, DownloadList, DownloadSources, …, PendingUserDataStore) " +
                "instead."
        }
    }

    /** Fails with one [message] line per violation, sorted, when there is any. */
    private fun assertNone(violations: Set<String>, message: (String) -> String) {
        if (violations.isNotEmpty())
            fail(violations.sorted().joinToString("\n", transform = message))
    }

    /**
     * Files that import [name] by its name or through a wildcard import of its package, but for
     * those where it is [allowed].
     */
    private fun filesImporting(name: String, allowed: (String) -> Boolean): Set<String> =
        konsistScope.files
            .filter { file ->
                file.imports.any {
                    it.name == name ||
                        (it.isWildcard &&
                            it.name.removeSuffix(".*") == name.substringBeforeLast('.'))
                }
            }
            .map { ProjectTree.relativePath(java.io.File(it.path)) }
            .filterNot(allowed)
            .toSet() + ProjectTree.productionJavaFiles.filter { (path, file) ->
                !allowed(path) && javaNames(file.readText(), name)
            }.keys

    companion object {
        private const val ARCHIVE_PACKAGE = "dev.jdtech.jellyfin.player.local.archive"
        private const val ARCHIVE_PATH = "player/local/src/main/java/dev/jdtech/jellyfin/player/local/archive/"
        private val ARCHIVE_JAVA_FILES = setOf(
            "ArchiveStageOwner", "BoundedDeflate", "BoundedZip32", "ManualZipSubtitleSession",
            "PrivateArchiveStage", "SelectedSrt", "StrictSrt", "VerifiedSrtSidecar",
        ).map { "$ARCHIVE_PATH$it.java" }.toSet()

        // Conservative source checks, not a general Java semantic parser. Reject
        // the simple identifier as well as the full name (including whitespace).
        private fun compactJava(source: String): String = source.filterNot(Char::isWhitespace)

        private fun javaNames(source: String, name: String): Boolean =
            name in compactJava(source) ||
                Regex("\\b" + Regex.escape(name.substringAfterLast('.')) + "\\b").containsMatchIn(source)

        /**
         * No Gradle classpath, source path, annotation processors or generated source.
         * javac must resolve all ordinary type references solely against Java 8's API
         * and the supplied compilation units. This does not claim sandboxing at runtime.
         */
        private fun standaloneJavaCompile(files: List<File>): Pair<Int, String> {
            val compiler = checkNotNull(ToolProvider.getSystemJavaCompiler()) { "JDK compiler required" }
            val temporary = Files.createTempDirectory("erkvision-archive-javac-").toFile()
            try {
                val empty = temporary.resolve("empty").apply { mkdir() }
                val output = temporary.resolve("classes").apply { mkdir() }
                val diagnostics = ByteArrayOutputStream()
                val args = listOf(
                    "--release", "8", "-encoding", "UTF-8", "-proc:none",
                    "-classpath", empty.absolutePath, "-sourcepath", empty.absolutePath,
                    "-d", output.absolutePath,
                ) + files.map { it.absolutePath }
                val exit = compiler.run(null, diagnostics, diagnostics, *args.toTypedArray())
                return exit to diagnostics.toString("UTF-8")
            } finally {
                temporary.deleteRecursively()
            }
        }

        /** Built from parts, so this module never shows up in a search of the tree for it. */
        private const val SDK = "org.jellyfin" + ".sdk"
        private const val SDK_PACKAGE = "$SDK."
        private const val JELLYFIN_API = "dev.jdtech.jellyfin.api.JellyfinApi"
        private const val SERVER_DAO = "dev.jdtech.jellyfin.database.ServerDatabaseDao"
        private const val TARGET_DOC = "docs/areas/architecture.md, recipe 5"

        /** The composition roots, the only modules that may depend on a server adapter (R7). */
        private val APP_MODULES = setOf("app/phone", "app/tv")

        /**
         * How a build file names the module at [path] (`server/jellyfin`): the type-safe accessor
         * (`projects.server.jellyfin`) or the project path (`project(":server:jellyfin")`).
         */
        private fun adapterDependencyMarkers(path: String): Set<String> =
            setOf("projects." + path.replace('/', '.'), "\":" + path.replace('/', ':') + "\"")

        /**
         * What marks an SDK dependency in a build file: the Maven group, and the accessor of every
         * catalog library in that group (`jellyfin-core = { group = "<sdk>", … }` gives
         * `libs.jellyfin.core`), so a new alias is caught too.
         */
        private val sdkDependencyMarkers: Set<String> by lazy {
            val aliases =
                ProjectTree.versionCatalog
                    .readLines()
                    .filter { "\"$SDK\"" in it || "\"$SDK:" in it }
                    .map {
                        "libs." + it.substringBefore('=').trim().replace('-', '.').replace('_', '.')
                    }
            setOf(SDK) + aliases
        }

        /** About 900 today; far fewer means the tree was not found. */
        private const val MIN_PRODUCTION_FILES = 600

        /**
         * The production files, parsed once. The list is built from [ProjectTree] rather than
         * `Konsist.scopeFromProject()`, which would also parse every copy of the repository under
         * `.claude/worktrees/` when run from the main checkout.
         */
        private val konsistScope by lazy {
            // Konsist resolves the paths against the root it finds itself.
            val konsistRoot = java.io.File(Konsist.projectRootPath)
            Konsist.scopeFromFiles(
                ProjectTree.productionKotlinFiles.values.map { it.relativeTo(konsistRoot).path },
            )
        }
    }
}
