package dev.jdtech.jellyfin.core.presentation.dummy

import dev.jdtech.jellyfin.domain.common.model.toServerAddressId
import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.server.model.DiscoveredServer
import dev.jdtech.jellyfin.domain.server.model.Server
import dev.jdtech.jellyfin.domain.server.model.ServerAddress

val dummyDiscoveredServer =
    DiscoveredServer(
        id = "".toServerId(),
        name = "Demo server",
        address = "https://demo.jellyfin.org/stable",
    )

val dummyServer =
    Server(
        id = "".toServerId(),
        name = "Demo server",
        currentServerAddressId = "6f048d8b-aab4-4c97-9b05-8e7de4e6d604".toServerAddressId(),
        currentUserId = randomUserId(),
    )

val dummyServerAddress =
    ServerAddress(
        id = "6f048d8b-aab4-4c97-9b05-8e7de4e6d604".toServerAddressId(),
        address = "http://192.168.0.10:8096",
        serverId = "".toServerId(),
    )
