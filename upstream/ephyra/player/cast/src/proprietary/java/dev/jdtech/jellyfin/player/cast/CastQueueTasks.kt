package dev.jdtech.jellyfin.player.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** Sequential lookup and accepted insertions share a visit owner, not each other's cancellation. */
internal suspend fun superviseCastQueue(
    onFailure: (Exception) -> Unit,
    lookups: suspend (insert: (suspend () -> Unit) -> Unit) -> Unit,
) = supervisorScope {
    fun task(block: suspend () -> Unit) {
        launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e)
            }
        }
    }
    task { lookups { task(it) } }
}
