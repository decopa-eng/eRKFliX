package dev.jdtech.jellyfin.application.settings.port

import dev.jdtech.jellyfin.domain.common.model.UserId
import kotlinx.coroutines.flow.Flow

/**
 * #969: the user of the saved server session, the copy the API client starts with (#250). The flow
 * gives the current value when collected, then every change.
 */
fun interface SignedInUser {
    fun observe(): Flow<UserId?>
}
