package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Single-process local snapshot adapter. Use one app-scoped instance in the composition root.
 * No tokens, PIN secrets or server credentials belong in this file.
 * Corrupt, unsupported or unreadable snapshots fail closed, not reset.
 */
class FileHouseholdProfileStore(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : HouseholdProfileStore {
    private val lock = Any()

    override suspend fun read(): HouseholdProfiles = withContext(io) {
        synchronized(lock) { load() }
    }

    override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles =
        withContext(io) {
            synchronized(lock) {
                val next = transform(load())
                persist(next)
                next
            }
        }

    private fun load(): HouseholdProfiles {
        val path = file.toPath()
        if (Files.notExists(path)) return HouseholdProfiles()
        return Json.decodeFromString<HouseholdProfiles>(String(Files.readAllBytes(path), Charsets.UTF_8))
    }

    private fun persist(state: HouseholdProfiles) {
        val target = file.absoluteFile.toPath()
        val parent = requireNotNull(target.parent)
        Files.createDirectories(parent)
        val pending = Files.createTempFile(parent, ".household-", ".pending")
        try {
            FileOutputStream(pending.toFile()).use {
                it.write(Json.encodeToString(HouseholdProfiles.serializer(), state).toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            // Never replace the previous snapshot with a partially written one.
            Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(pending)
        }
    }
}
