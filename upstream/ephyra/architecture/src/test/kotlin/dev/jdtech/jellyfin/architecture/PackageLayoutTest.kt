package dev.jdtech.jellyfin.architecture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R29 (#971). A file of `domain` or `application` is in a package that says its layer, its area and
 * what it is: `dev.jdtech.jellyfin.domain.<area>.<kind>` or
 * `dev.jdtech.jellyfin.application.<area>.<kind>`, in the folder of that package. The kinds of
 * `domain` are `model` (a type), `rule` (a decision over those types) and `port` (what an adapter
 * implements, with the types it speaks); those of `application` are `port` and `service` (what
 * composes ports). The tests follow the file they test.
 *
 * Before #971 the packages said where the code came from (`models`, `repository`, `domain.ports`,
 * `profilelock`, `utils`), and ports sat in three places. The areas are the words of the glossary
 * (`docs/architecture/README.md`); `common` is for what every area uses, the ids and `Ticks`. A new
 * area is a line in [AREAS], added on purpose.
 */
class PackageLayoutTest {

    @Test
    fun `R29 a file of domain or application is in a package of its layer, area and kind`() {
        val violations = LAYERS.flatMap { (module, kinds) ->
            val files = ProjectTree.kotlinFiles.filterKeys { it.startsWith("$module/src/") }
            assertTrue(files.isNotEmpty(), "No Kotlin file under $module")
            files.mapNotNull { (path, file) ->
                problemOf(path, file.readText(), module, kinds)?.let { "$path: $it" }
            }
        }
        assertEquals(
            emptyList(),
            violations,
            "domain and application are laid out by layer, area and kind (R29, " +
                "docs/architecture/README.md): move the file, or add the area on purpose.",
        )
    }

    @Test
    fun `R29 reads the package and the folder`() {
        val kinds = LAYERS.getValue("domain")
        fun problem(folder: String, pkg: String) =
            problemOf("domain/src/main/kotlin/$folder/A.kt", "package $pkg\n", "domain", kinds)

        val base = "dev/jdtech/jellyfin"
        assertEquals(null, problem("$base/domain/catalog/model", "$ROOT.domain.catalog.model"))
        assertTrue(problem("$base/models", "$ROOT.models") != null)
        assertTrue(problem("$base/domain/ports", "$ROOT.domain.ports") != null)
        assertTrue(problem("$base/domain/catalog/service", "$ROOT.domain.catalog.service") != null)
        assertTrue(problem("$base/domain/films/model", "$ROOT.domain.films.model") != null)
        assertTrue(problem("$base/domain/catalog/model/x", "$ROOT.domain.catalog.model.x") != null)
        assertTrue(problem("$base/models", "$ROOT.domain.catalog.model") != null)
    }

    private companion object {
        const val ROOT = "dev.jdtech.jellyfin"

        /** Module to the kinds of package it has. */
        val LAYERS =
            mapOf(
                "domain" to setOf("model", "rule", "port"),
                "application" to setOf("port", "service"),
            )

        val AREAS =
            setOf(
                "catalog",
                "common",
                "device",
                "downloads",
                "log",
                "metadata",
                "playback",
                "profiles",
                "ratings",
                "server",
                "settings",
                "userdata",
            )

        val PACKAGE = Regex("""^package ([\w.]+)""", RegexOption.MULTILINE)

        /** What is wrong with the package of the file at [path], or null. */
        fun problemOf(path: String, text: String, module: String, kinds: Set<String>): String? {
            val pkg = PACKAGE.find(text)?.groupValues?.get(1) ?: return "no package"
            val parts = pkg.removePrefix("$ROOT.").split('.')
            val folder = path.substringBeforeLast('/')
            return when {
                !pkg.startsWith("$ROOT.$module.") || parts.size != 3 ->
                    "package $pkg is not $ROOT.$module.<area>.<kind>"
                parts[1] !in AREAS -> "${parts[1]} is not an area ($AREAS)"
                parts[2] !in kinds -> "${parts[2]} is not a kind of $module ($kinds)"
                !folder.endsWith("/" + pkg.replace('.', '/')) ->
                    "package $pkg is not the folder $folder"
                else -> null
            }
        }
    }
}
