package dev.jdtech.jellyfin.application.settings.port

/** #969: how a library is sorted and filtered, kept between visits. Read again on each call. */
interface LibrarySettings {
    /** The sort field, as the server names it (`SortName`, `DateCreated`, …). */
    var sortBy: String

    /** `Ascending` or `Descending`. */
    var sortOrder: String

    /** Whether the library hides what was watched. */
    var filterWatched: Boolean
}
