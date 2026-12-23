package dev.jdtech.jellyfin.film.presentation

import dev.jdtech.jellyfin.core.Constants
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.models.CollectionSection
import dev.jdtech.jellyfin.models.UiText

/**
 * CE (#1076): the section of the movies of one [Movie.kind] among [movies], or null when there are
 * none. Favourites and Downloads list movies, music videos and home videos apart.
 */
fun movieSection(kind: ItemKind, movies: List<Movie>): CollectionSection? {
    val ofKind = movies.filter { it.kind == kind }
    if (ofKind.isEmpty()) return null
    return when (kind) {
        ItemKind.MUSIC_VIDEO ->
            CollectionSection(
                Constants.FAVORITE_TYPE_MUSIC_VIDEOS,
                UiText.StringResource(CoreR.string.ce_music_videos_label),
                ofKind,
            )
        ItemKind.VIDEO ->
            CollectionSection(
                Constants.FAVORITE_TYPE_HOME_VIDEOS,
                UiText.StringResource(CoreR.string.ce_home_videos_label),
                ofKind,
            )
        else ->
            CollectionSection(
                Constants.FAVORITE_TYPE_MOVIES,
                UiText.StringResource(CoreR.string.movies_label),
                ofKind,
            )
    }
}
