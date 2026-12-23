package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.application.server.port.CurrentAccount
import dev.jdtech.jellyfin.domain.common.model.UserId
import dev.jdtech.jellyfin.domain.common.model.toUserId

/**
 * The signed-in [user] of the tests, or none when it is null: [getUserId] then throws as the
 * repository does. The rest of the account is not used by the tests that take it.
 */
class FakeCurrentAccount(var user: UserId? = "00000000-0000-0000-0000-000000000001".toUserId()) :
    CurrentAccount {
    override fun getUserId(): UserId = user ?: throw IllegalStateException("No user signed in")

    override suspend fun getServerInfo() = error("not used")

    override suspend fun refreshCurrentUserImage() = error("not used")

    override suspend fun autoPlayNextEpisode(): Boolean? = error("not used")
}
