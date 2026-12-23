package dev.jdtech.jellyfin.setup.presentation.servers

import dev.jdtech.jellyfin.domain.server.model.ServerWithAddresses

data class ServersState(val servers: List<ServerWithAddresses> = emptyList())
