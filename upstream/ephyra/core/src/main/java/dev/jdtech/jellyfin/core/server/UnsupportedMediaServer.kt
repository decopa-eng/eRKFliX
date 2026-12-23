package dev.jdtech.jellyfin.core.server

import dev.jdtech.jellyfin.core.presentation.session.NoServerSession
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.EpisodeField
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemsPage
import dev.jdtech.jellyfin.domain.catalog.model.Library
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.catalog.model.Person
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.catalog.model.Segment
import dev.jdtech.jellyfin.domain.catalog.model.Show
import dev.jdtech.jellyfin.domain.catalog.port.ItemExtrasPort
import dev.jdtech.jellyfin.domain.catalog.port.ItemListPort
import dev.jdtech.jellyfin.domain.catalog.port.ItemPort
import dev.jdtech.jellyfin.domain.catalog.port.ItemQuery
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.domain.playback.port.PlaybackPort
import dev.jdtech.jellyfin.domain.playback.port.PlaybackReport
import dev.jdtech.jellyfin.domain.playback.port.PlaybackRequest
import dev.jdtech.jellyfin.domain.server.model.ServerCapabilities
import dev.jdtech.jellyfin.domain.server.model.ServerInfo
import dev.jdtech.jellyfin.domain.server.model.ServerType
import dev.jdtech.jellyfin.domain.server.port.MediaServer
import dev.jdtech.jellyfin.domain.server.port.ServerInfoPort
import dev.jdtech.jellyfin.domain.server.port.ServerSession
import dev.jdtech.jellyfin.domain.server.port.UnsupportedServerTypeException
import dev.jdtech.jellyfin.domain.userdata.model.ResumeThresholds
import dev.jdtech.jellyfin.domain.userdata.port.UserDataPort
import java.time.LocalDateTime

/**
 * #770: a server of a type this build has no adapter for, [storedType] as saved. It offers nothing
 * ([ServerCapabilities.NONE]), has no session ([NoServerSession]), and every request throws
 * [UnsupportedServerTypeException], which the screens show as a load error the way they show any
 * other failed load. The URLs, which are not requests, are null as without a server. Downloads
 * still open from Room, and the server can be switched or removed in the settings.
 */
internal class UnsupportedMediaServer(private val storedType: String) : MediaServer {
    private fun unsupported(): Nothing = throw UnsupportedServerTypeException(storedType)

    /** There is no [ServerType] for it. Nothing outside the selector asks. */
    override val type: ServerType
        get() = unsupported()

    override val capabilities: ServerCapabilities = ServerCapabilities.NONE

    override val session: ServerSession = NoServerSession

    /** Every part of the catalog, failing alike. */
    private val catalog =
        object : ItemPort, ItemListPort, ItemExtrasPort, ServerInfoPort {
            override suspend fun serverInfo(): ServerInfo = unsupported()

            override suspend fun libraries(): List<Library> = unsupported()

            override suspend fun userViews(): List<Library> = unsupported()

            override suspend fun item(id: ItemId): Item? = unsupported()

            override suspend fun movie(id: ItemId): Movie = unsupported()

            override suspend fun show(id: ItemId): Show = unsupported()

            override suspend fun season(id: ItemId): Season = unsupported()

            override suspend fun episode(id: ItemId): Episode = unsupported()

            override suspend fun items(query: ItemQuery, includeTotal: Boolean): ItemsPage =
                unsupported()

            override suspend fun itemCount(query: ItemQuery, nameLessThan: String?): Int =
                unsupported()

            override suspend fun randomItemsWithBackdrop(
                kinds: List<ItemKind>,
                limit: Int,
            ): List<Item> = unsupported()

            override suspend fun person(id: ItemId): Person = unsupported()

            override suspend fun personItems(
                personIds: List<ItemId>,
                kinds: List<ItemKind>?,
                recursive: Boolean,
                limit: Int?,
            ): List<Item> = unsupported()

            override suspend fun favorites(): List<Item> = unsupported()

            override suspend fun search(query: String, kinds: List<ItemKind>?): List<Item> =
                unsupported()

            override suspend fun suggestions(): List<Item> = unsupported()

            override suspend fun resumeItems(): List<Item> = unsupported()

            override suspend fun latest(parentId: ItemId, kinds: List<ItemKind>?): List<Item> =
                unsupported()

            override suspend fun seasons(seriesId: ItemId): List<Season> = unsupported()

            override suspend fun nextUp(
                seriesId: ItemId?,
                dateCutoff: LocalDateTime?,
            ): List<Episode> = unsupported()

            override suspend fun episodes(
                seriesId: ItemId,
                seasonId: ItemId?,
                fields: Set<EpisodeField>?,
                startItemId: ItemId?,
                limit: Int?,
            ): List<Episode> = unsupported()

            override suspend fun similar(itemId: ItemId, limit: Int): List<Item> = unsupported()

            override suspend fun extras(
                itemId: ItemId,
                localTrailers: Boolean,
                specialFeatures: Boolean,
            ): List<Movie> = unsupported()

            override suspend fun collectionsOf(itemId: ItemId): List<Item> = unsupported()

            override suspend fun themeSongUrl(itemId: ItemId): String? = unsupported()
        }

    override val items: ItemPort = catalog
    override val itemLists: ItemListPort = catalog
    override val itemExtras: ItemExtrasPort = catalog
    override val info: ServerInfoPort = catalog

    override val userData: UserDataPort =
        object : UserDataPort {
            override suspend fun setFavorite(itemId: ItemId, favorite: Boolean) = unsupported()

            override suspend fun setPlayed(itemId: ItemId, played: Boolean) = unsupported()
        }

    override val playback: PlaybackPort =
        object : PlaybackPort {
            override suspend fun sources(request: PlaybackRequest): List<ItemSource> = unsupported()

            override suspend fun segments(itemId: ItemId): List<Segment> = unsupported()

            override suspend fun trickplayTile(
                itemId: ItemId,
                width: Int,
                index: Int,
                mediaSourceId: MediaSourceId?,
            ): ByteArray? = unsupported()

            override fun chapterImageUrl(itemId: ItemId, chapterIndex: Int, tag: String): String? =
                null

            override fun seasonBackdropUrl(seasonId: ItemId): String? = null

            override suspend fun reportStart(report: PlaybackReport) = unsupported()

            override suspend fun reportProgress(report: PlaybackReport) = unsupported()

            override suspend fun reportStopped(report: PlaybackReport) = unsupported()

            override suspend fun resumeThresholds(): ResumeThresholds? = unsupported()
        }
}
