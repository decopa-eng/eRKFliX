package dev.jdtech.jellyfin.domain.server.model

import dev.jdtech.jellyfin.domain.common.model.ServerId

/** What a server says about itself without a login. */
data class ServerInfo(
    val id: ServerId,
    val name: String,
    val version: String?,
    val product: String?,
)
