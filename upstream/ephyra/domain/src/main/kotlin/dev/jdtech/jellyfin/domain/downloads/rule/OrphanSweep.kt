package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.looksLikeJellyfinId
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadFiles
import java.io.File

// The rules of the downloader's orphan sweep (#379, #848; ADR 0003 step 8). `DownloaderImpl` in
// `downloads` reads the disk, the rows and the engine, asks these, and deletes.

/**
 * CE (#379): how old an untracked finished file, or an artwork folder's newest file, must be before
 * the sweep removes it. The sweep runs daily, so the space comes back within two days.
 */
const val ORPHAN_MIN_AGE_MS = 24L * 60 * 60 * 1000

/**
 * Returns true if the file at [path] under one of the [downloadRoots] should be deleted by the
 * orphan sweep.
 * - A `.download` partial goes when no source row ([knownPaths]) and no running engine task
 *   ([livePaths]) writes to it.
 * - A finished file (CE, #379) goes only when nothing can still claim it: no row has its path, in
 *   any case or with a trailing separator, with or without `.download` ([knownFinalPaths] covers a
 *   download being renamed while its row still has the `.download` path), no running task ends in
 *   it, and it was last written at least [minAgeMs] before [now]. An unknown or future modification
 *   time keeps it.
 */
fun shouldDeleteOrphanFile(
    path: String,
    lastModified: Long,
    now: Long,
    downloadRoots: List<String>,
    knownPaths: Set<String>,
    knownFinalPaths: Set<String>,
    livePaths: Set<String>,
    minAgeMs: Long = ORPHAN_MIN_AGE_MS,
): Boolean {
    if (!isUnderMountedRoot(path, downloadRoots)) return false
    if (DownloadFiles.isPartial(path)) {
        if (path in knownPaths) return false
        if (path in livePaths) return false
        return true
    }
    if (knownPaths.any { sameSweepPath(it, path) }) return false
    if (knownFinalPaths.any { sameSweepPath(it, path) }) return false
    if (livePaths.any { sameSweepPath(DownloadFiles.finalPath(it), path) }) return false
    return isOldEnough(lastModified, now, minAgeMs)
}

/**
 * Returns true if the folder `files/images/<dirName>` or `files/trickplay/<dirName>` belongs to no
 * movie, show, season or episode row ([knownItemIds], every server and user) and its newest file is
 * at least [minAgeMs] old. Only the download code writes there, always for an item it has a row
 * for. A name that is not an item id is never deleted.
 */
fun shouldDeleteOrphanArtwork(
    dirName: String,
    newestModified: Long,
    now: Long,
    knownItemIds: Set<ItemId>,
    minAgeMs: Long = ORPHAN_MIN_AGE_MS,
): Boolean {
    val name = dirName.lowercase()
    if (!name.looksLikeJellyfinId()) return false
    val id = name.toItemId()
    if (id in knownItemIds) return false
    return isOldEnough(newestModified, now, minAgeMs)
}

/**
 * Returns true if the empty folder at [path] under a download root may be removed: never the root
 * itself, and only once it is [minAgeMs] old, so a folder a new download has just made stays.
 */
fun shouldPruneEmptyDir(
    path: String,
    isEmpty: Boolean,
    lastModified: Long,
    now: Long,
    downloadRoots: List<String>,
    minAgeMs: Long = ORPHAN_MIN_AGE_MS,
): Boolean =
    isEmpty && isUnderMountedRoot(path, downloadRoots) && isOldEnough(lastModified, now, minAgeMs)

private fun isOldEnough(lastModified: Long, now: Long, minAgeMs: Long): Boolean =
    lastModified in 1..now && now - lastModified >= minAgeMs

private fun sameSweepPath(a: String, b: String): Boolean =
    a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true)

/**
 * Returns true if [path] starts with one of the [mountedRoots] paths, meaning it is on an
 * accessible volume. Paths on unmounted/ejected volumes cannot be judged for existence — we must
 * not make sweep decisions about them. ([File.separator] is `/` on Android; it lets the unit tests
 * run on Windows too.)
 */
internal fun isUnderMountedRoot(path: String, mountedRoots: List<String>): Boolean =
    mountedRoots.any {
        path.startsWith("$it/") || path.startsWith("$it${File.separator}")
    }

/**
 * Returns true if the sweep removes a finished download whose row has [path]: its file is gone
 * ([fileExists] false) from a volume in [mountedRoots]. On a volume it cannot see, it cannot tell.
 */
fun isGoneFinishedSource(path: String, fileExists: Boolean, mountedRoots: List<String>): Boolean =
    isUnderMountedRoot(path, mountedRoots) && !fileExists

/** What the sweep does with a download in progress, a row whose path has the `.download` name. */
enum class ActiveSourceSweep {
    /** On a volume the sweep cannot see: nothing. */
    SKIP,

    /**
     * CE (#848): renamed when the app stopped, before its row was updated. The file is complete, so
     * the sweep finishes the finalize, as the start does, if it comes first. Should that fail, the
     * row stays for the next start.
     */
    FINISH_FINALIZE,

    /** No engine task writes it and its file is gone: the download's rows and files go. */
    REMOVE,

    /** Still being written, or its partial file is there for a resume. */
    KEEP,
}

/**
 * What the sweep does with the download in progress at [path]: [renamedBeforeStop] says its file
 * has its final name already and no engine task knows it, [engineAlive] that the engine has a task
 * for its download id, [fileExists] that its `.download` file is there.
 */
fun sweepActiveSource(
    path: String,
    mountedRoots: List<String>,
    renamedBeforeStop: Boolean,
    engineAlive: Boolean,
    fileExists: Boolean,
): ActiveSourceSweep =
    when {
        !isUnderMountedRoot(path, mountedRoots) -> ActiveSourceSweep.SKIP
        renamedBeforeStop -> ActiveSourceSweep.FINISH_FINALIZE
        !engineAlive && !fileExists -> ActiveSourceSweep.REMOVE
        else -> ActiveSourceSweep.KEEP
    }
