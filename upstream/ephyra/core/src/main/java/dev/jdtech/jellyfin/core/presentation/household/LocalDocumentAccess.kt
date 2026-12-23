package dev.jdtech.jellyfin.core.presentation.household

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles

/** The OS holds URI grants. Household snapshots contain only hashed document keys. */
internal class LocalDocumentAccess(private val resolver: ContentResolver) {
    fun find(media: HouseholdMediaKey): Uri? {
        if (media.provider != "local-document") return null
        return resolver.persistedUriPermissions.firstOrNull {
            it.isReadPermission && it.uri.scheme == "content" && localDocumentKey(it.uri.toString()) == media
        }?.uri
    }

    fun retain(uri: Uri): Boolean {
        require(uri.scheme == "content")
        val media = localDocumentKey(uri.toString())
        if (find(media) != null) return false
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return true
    }

    fun release(uri: Uri) {
        resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Grants are app-wide, so retain them while another profile has opted in. */
    fun releaseIfUnused(media: HouseholdMediaKey, state: HouseholdProfiles) {
        if (state.viewing.any { it.media == media && it.reopenAllowed }) return
        find(media)?.let(::release)
    }
}
