package dev.jdtech.jellyfin.application.server.port

import dev.jdtech.jellyfin.domain.common.model.ServerId
import kotlinx.coroutines.flow.Flow

/**
 * #969: [CurrentServerId] for the screens that follow it or pick another server. The app provides
 * the implementation, over the same preference.
 */
interface CurrentServerSelection : CurrentServerId {
    /** The current server when collected, then every change. */
    fun observe(): Flow<ServerId?>

    /** Makes [id] the current server, or none. */
    fun select(id: ServerId?)
}
