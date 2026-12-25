package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindingRecovery
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.NoSuchFileException
import java.nio.charset.CharacterCodingException
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One app-scoped instance, ordinary process only. Composition root must use
 * a dedicated no-backup file, never the household archive or synced state.
 * No paths, credentials, media URLs or playback permission are stored.
 */
class FileLocalMetadataBindings(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : LocalMetadataBindings, LocalMetadataBindingRecovery {
    @Serializable
    private data class Record(
        val profile: String, val item: String, val edition: String,
        val kind: String, val id: Int,
    ) {
        fun scope() = LocalMetadataScope(profile, HouseholdMediaKey("local-document", item, edition))
        fun metadata() = MetadataId(MetadataKind.valueOf(kind), id)
    }

    @Serializable
    private data class Snapshot(val version: Int, val entries: List<Record>)

    private val lock = Any()

    private class Corrupt : IllegalStateException("Malformed metadata association file")

    private fun load(): Map<LocalMetadataScope, MetadataId> {
        val path = file.toPath()
        val attributes = try {
            Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        } catch (_: NoSuchFileException) {
            return emptyMap()
        }
        // Never follow a foreign object or classify permission/I/O errors as corruption.
        check(attributes.isRegularFile) { "Invalid metadata association file type" }
        // A too-large file may contain a future format; never erase it automatically.
        check(attributes.size() <= MAX_BYTES) { "Metadata association file exceeds inspection limit" }
        val bytes = Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                check(read > 0 && read <= MAX_BYTES - output.size()) {
                    "Metadata binding storage limit exceeded"
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
        val text = try { bytes.decodeToString(throwOnInvalidSequence = true) }
        catch (_: CharacterCodingException) { throw Corrupt() }
        // Bound nesting before passing untrusted bytes to the JSON parser.
        // Deeply nested unknown schemas are preserved, not reset.
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { depth++; check(depth <= 16) { "Metadata JSON nesting exceeds inspection limit" } }
                '}', ']' -> depth--
            }
        }
        val root = try { Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: throw Corrupt() }
        catch (_: kotlinx.serialization.SerializationException) { throw Corrupt() }
        val version = root["version"] as? kotlinx.serialization.json.JsonPrimitive
        check(version != null && !version.isString && version.content == "1") {
            "Unknown metadata association format; preserve file"
        }
        val snapshot = try { Json.decodeFromString<Snapshot>(text) }
        catch (_: kotlinx.serialization.SerializationException) { throw Corrupt() }
        check(snapshot.version == 1)
        check(snapshot.entries.size <= MAX_ENTRIES) { "Metadata association count exceeds inspection limit" }
        val entries = try { snapshot.entries.associate { it.scope() to it.metadata() } }
        catch (_: IllegalArgumentException) { throw Corrupt() }
        if (entries.size != snapshot.entries.size) throw Corrupt()
        return entries
    }

    override suspend fun status(): LocalMetadataBindingRecovery.Status = withContext(io) {
        synchronized(lock) {
            try { load(); LocalMetadataBindingRecovery.Status.HEALTHY }
            catch (_: Corrupt) { LocalMetadataBindingRecovery.Status.CORRUPT }
        }
    }

    override suspend fun resetCorrupt(): Boolean = withContext(io) {
        synchronized(lock) {
            try {
                load()
                false
            } catch (_: Corrupt) {
                persist(emptyMap())
                check(load().isEmpty())
                true
            }
        }
    }

    private fun persist(entries: Map<LocalMetadataScope, MetadataId>) {
        check(entries.size <= MAX_ENTRIES)
        val records = entries.map { (scope, id) ->
            Record(scope.profileId, scope.media.item, scope.media.edition, id.kind.name, id.id)
        }
        val bytes = Json.encodeToString(Snapshot.serializer(), Snapshot(1, records)).encodeToByteArray()
        check(bytes.size <= MAX_BYTES)
        val path = file.absoluteFile.toPath()
        val parent = requireNotNull(path.parent)
        Files.createDirectories(parent)
        val pending = Files.createTempFile(parent, ".tmdb-binding-", ".pending")
        try {
            FileOutputStream(pending.toFile()).use { it.write(bytes); it.fd.sync() }
            Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(pending) }
    }

    override suspend fun find(scope: LocalMetadataScope): MetadataId? = withContext(io) {
        synchronized(lock) { load()[scope] }
    }

    override suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?): Unit =
        withContext(io) {
            synchronized(lock) {
                val entries = load().toMutableMap()
                check(entries[scope] == expected) { "Stale metadata association" }
                if (expected != chosen) {
                    if (chosen == null) entries.remove(scope) else entries[scope] = chosen
                    persist(entries)
                }
            }
        }

    override suspend fun removeProfile(profileId: String) = removeProfiles(setOf(profileId))

    override suspend fun removeProfiles(profileIds: Set<String>): Unit = withContext(io) {
        require(profileIds.all { it.length in 1..128 && it.none { c -> c.isISOControl() } })
        if (profileIds.isEmpty()) return@withContext
        synchronized(lock) {
            val current = load()
            val next = current.filterKeys { it.profileId !in profileIds }
            if (next.size != current.size) persist(next)
        }
    }

    private companion object {
        const val MAX_BYTES = 1024 * 1024
        const val MAX_ENTRIES = 4096
    }
}
