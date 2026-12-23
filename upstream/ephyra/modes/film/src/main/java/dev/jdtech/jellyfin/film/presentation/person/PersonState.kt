package dev.jdtech.jellyfin.film.presentation.person

import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.catalog.model.Person
import dev.jdtech.jellyfin.domain.catalog.model.Show

data class PersonState(
    val person: Person? = null,
    val starredInMovies: List<Movie> = emptyList(),
    val starredInShows: List<Show> = emptyList(),
    val isLoading: Boolean = false,
    val error: Exception? = null,
)
