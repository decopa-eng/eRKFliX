package dev.jdtech.jellyfin.core.presentation.dummy

import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.server.model.User

val dummyUser = User(id = randomUserId(), name = "Username", serverId = "".toServerId())

val dummyUsers = listOf(dummyUser)
