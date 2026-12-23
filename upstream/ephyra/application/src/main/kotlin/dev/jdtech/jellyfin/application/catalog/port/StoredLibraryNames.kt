package dev.jdtech.jellyfin.application.catalog.port

import dev.jdtech.jellyfin.application.catalog.service.StoredLibraries
import dev.jdtech.jellyfin.domain.catalog.model.CollectionType

/**
 * CE (#775): the names of the stored libraries ([StoredLibraries]), from the app's strings (the
 * data module has none). #899: here, so `core` provides it without depending on data.
 */
fun interface StoredLibraryNames {
    fun nameOf(type: CollectionType): String

    companion object {
        val ENGLISH = StoredLibraryNames {
            when (it) {
                CollectionType.Movies -> "Movies"
                CollectionType.MusicVideos -> "Music Videos"
                CollectionType.HomeVideos -> "Home Videos"
                else -> "TV Shows"
            }
        }
    }
}
