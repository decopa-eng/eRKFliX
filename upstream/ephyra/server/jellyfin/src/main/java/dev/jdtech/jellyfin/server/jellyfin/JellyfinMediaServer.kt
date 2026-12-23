package dev.jdtech.jellyfin.server.jellyfin

import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.domain.catalog.port.ItemExtrasPort
import dev.jdtech.jellyfin.domain.catalog.port.ItemListPort
import dev.jdtech.jellyfin.domain.catalog.port.ItemPort
import dev.jdtech.jellyfin.domain.playback.port.PlaybackPort
import dev.jdtech.jellyfin.domain.server.model.ServerCapabilities
import dev.jdtech.jellyfin.domain.server.model.ServerType
import dev.jdtech.jellyfin.domain.server.port.ActiveServer
import dev.jdtech.jellyfin.domain.server.port.MediaServer
import dev.jdtech.jellyfin.domain.server.port.ServerInfoPort
import dev.jdtech.jellyfin.domain.server.port.ServerSession
import dev.jdtech.jellyfin.domain.userdata.port.UserDataPort

/**
 * A Jellyfin server (#757): its ports, all over the app's one client.
 *
 * #899: [pin] is the value its catalog, user data and playback talk to ([at]); without one, the
 * holder's value at each read. The [session] always follows the holder.
 */
class JellyfinMediaServer(
    private val api: JellyfinApi,
    private val deviceProfiles: JellyfinDeviceProfiles,
    override val session: ServerSession = JellyfinServerSession(api),
    private val pin: ActiveServer? = null,
) : MediaServer {
    override val type: ServerType = ServerType.JELLYFIN

    /** #769: Jellyfin has every feature the app knows. */
    override val capabilities: ServerCapabilities = ServerCapabilities.ALL

    /** #967: one [JellyfinCatalog] is all four parts of the catalog. */
    private val catalog = JellyfinCatalog(api, pin)
    override val items: ItemPort = catalog
    override val itemLists: ItemListPort = catalog
    override val itemExtras: ItemExtrasPort = catalog
    override val info: ServerInfoPort = catalog
    override val userData: UserDataPort = JellyfinUserData(api, pin)
    override val playback: PlaybackPort = JellyfinPlayback(api, deviceProfiles, pin)

    /** #899: three small objects over the same client; made for each call that takes a port. */
    override fun at(active: ActiveServer): MediaServer =
        JellyfinMediaServer(api, deviceProfiles, session, active)
}
