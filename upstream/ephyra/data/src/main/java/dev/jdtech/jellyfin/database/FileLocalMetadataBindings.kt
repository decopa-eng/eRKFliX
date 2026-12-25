package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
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
) : LocalMetadataBindings {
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

    private fun load(): Map<LocalMetadataScope, MetadataId> {
        if (Files.notExists(file.toPath())) return emptyMap()
        // Avoid InputStream.readNBytes(int), unavailable on older Android releases.
        val bytes = file.inputStream().use { input ->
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
        val snapshot = Json.decodeFromString<Snapshot>(bytes.decodeToString(throwOnInvalidSequence = true))
        check(snapshot.version == 1 && snapshot.entries.size <= MAX_ENTRIES)
        val entries = snapshot.entries.associate { it.scope() to it.metadata() }
        check(entries.size == snapshot.entries.size) { "Duplicate metadata association" }
        return entries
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
