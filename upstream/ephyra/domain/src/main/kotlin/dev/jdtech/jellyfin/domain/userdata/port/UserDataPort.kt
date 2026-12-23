package dev.jdtech.jellyfin.domain.userdata.port

import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.playback.port.PlaybackPort

/**
 * The current user's marks on the server (#757). For a saved user who need not be the current one,
 * as the sync needs, see [UserDataSyncPort]. Failures are thrown as for [PlaybackPort]: the ones
 * the adapter recognizes as `ServerException`, any other exception as it is.
 */
interface UserDataPort {
    suspend fun setFavorite(itemId: ItemId, favorite: Boolean)

    suspend fun setPlayed(itemId: ItemId, played: Boolean)
}
