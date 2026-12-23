package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.domain.common.model.MediaStreamId
import dev.jdtech.jellyfin.domain.common.model.asString

// The names of the files a download writes (ADR 0003 step 8). `DownloaderImpl` in `downloads` puts
// them under the storage it picked, with the `.download` suffix of `DownloadFiles` while they are
// written.

/**
 * Builds a Plex-style relative path for a download.
 *
 * Movies: `Movie Name (2024) [<item id>]/Movie Name (2024).mkv`. Episodes: `Series Name [<series
 * id>]/S01/S01E05 - Episode Name [<item id>].mkv`. CE (#1068, #1079): the ids keep two items with
 * the same name apart (two home videos called "Clip" without a year, a remake from the same year,
 * two shows with one name in different libraries, episodes without a number, which are all S00E00,
 * or whose long names are the same up to the cut): with one path, a new download deleted the
 * other's partial file and its finish replaced the other's finished one.
 */
fun buildDownloadPath(item: Item, sourceId: MediaSourceId, extension: String): String {
    return when (item) {
        is Episode -> {
            val series =
                sanitize(item.seriesName.ifBlank { "Unknown Series" })
                    .takeUtf8Bytes(MAX_TITLE_BYTES)
            val sNum = "S%02d".format(item.parentIndexNumber)
            val eNum = "E%02d".format(item.indexNumber)
            val epName = sanitize(item.name).takeUtf8Bytes(MAX_TITLE_BYTES)
            "$series [${item.seriesId.asString()}]/$sNum/$sNum$eNum - $epName [${item.id.asString()}].$extension"
        }
        is Movie -> {
            val year = item.productionYear
            val title = sanitize(item.name).takeUtf8Bytes(MAX_TITLE_BYTES)
            val name = if (year != null) "$title ($year)" else title
            "$name [${item.id.asString()}]/$name.$extension"
        }
        else -> "${item.id.asString()}.${sourceId.asString()}.$extension"
    }
}

/**
 * A movie, series or episode title in a path is cut to this many UTF-8 bytes: with the year, the id
 * and the `.download` suffix, a folder or file name stays under the 255 bytes of ext4 and most
 * others.
 */
private const val MAX_TITLE_BYTES = 180

/**
 * The title in an external track's file name (`<title>.<source id>.<stream id>.<ext>.download`,
 * about 80 bytes besides the title) is cut to this many bytes, for the same 255.
 */
private const val MAX_SIDECAR_TITLE_BYTES = 150

/**
 * The longest start of this string that is at most [max] bytes in UTF-8, never half a character.
 */
internal fun String.takeUtf8Bytes(max: Int): String {
    var bytes = 0
    var end = 0
    while (end < length) {
        val codePoint = codePointAt(end)
        val size = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
        if (bytes + size > max) break
        bytes += size
        end += Character.charCount(codePoint)
    }
    return substring(0, end).trim()
}

/** Strips characters that are illegal in FAT32/exFAT/NTFS filenames. */
private fun sanitize(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().ifEmpty { "Unknown" }

/** Extracts the file extension from a stream URL, falling back to "mkv". */
fun guessExtension(url: String): String {
    // Jellyfin URLs look like .../stream.mkv?static=true&...
    val path = url.substringBefore('?')
    val ext = path.substringAfterLast('.', "").lowercase()
    return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext else "mkv"
}

/**
 * The file name of an external track of [itemName]'s source [sourceId], before the `.download`
 * suffix: `<title>.<source id>.<stream id>.<ext>`. The extension is the one of [streamUrl] when it
 * has one of one to five characters, else `sub`.
 */
fun sidecarFileName(
    itemName: String,
    sourceId: MediaSourceId,
    streamId: MediaStreamId,
    streamUrl: String,
): String {
    val streamExt = streamUrl.substringAfterLast('.', "").takeIf { it.length in 1..5 } ?: "sub"
    return "${sanitize(itemName).takeUtf8Bytes(MAX_SIDECAR_TITLE_BYTES)}.${sourceId.asString()}.${streamId.asString()}.$streamExt"
}
