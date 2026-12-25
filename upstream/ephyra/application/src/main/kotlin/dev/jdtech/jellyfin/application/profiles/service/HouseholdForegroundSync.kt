package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Caller owns a single resumed foreground scope. No background worker or picker.
 * Discovery never replaces mutual authentication. Each window owns its cleanup. */
class HouseholdForegroundSync(
    private val controls: HouseholdPairingControls,
    private val discovery: HouseholdPeerDiscovery,
) {
    suspend fun runWindow(): HouseholdPairingControls.ExchangeResult? {
        if (!discovery.automaticEnabled.value ||
            controls.status().state != HouseholdPairingControls.State.ACTIVE) return null
        return try {
            coroutineScope {
                val invalidated = async(start = CoroutineStart.UNDISPATCHED) {
                    discovery.awaitNetworkInvalidation()
                }
                val window = async { exchangeWindow() }
                try {
                    select<HouseholdPairingControls.ExchangeResult?> {
                        invalidated.onAwait { null }
                        window.onAwait { it }
                    }
                } finally {
                    window.cancel()
                    invalidated.cancel()
                }
            }
        } finally {
            discovery.stopDiscovery()
            discovery.stopAdvertising()
        }
    }

    private suspend fun exchangeWindow(): HouseholdPairingControls.ExchangeResult? {
        return when (controls.automaticRole()) {
                HouseholdPairingControls.AutomaticRole.INITIATOR -> {
                    val peer = discovery.discoverApproved() ?: return null
                    var sent = 0
                    var received = 0
                    withTimeout(30_000L) {
                        repeat(32) {
                            currentCoroutineContext().ensureActive()
                            if (!discovery.automaticEnabled.value) return@withTimeout
                            val round = controls.sync(discovery.openSocket(peer))
                            sent += round.sent
                            received += round.received
                            if (round.sent == 0 && round.received == 0) return@withTimeout
                        }
                    }
                    HouseholdPairingControls.ExchangeResult(sent, received)
                }
                HouseholdPairingControls.AutomaticRole.ACCEPTOR -> {
                    if (!discovery.hasLocalNetworkPermission()) return null
                    val address = discovery.localIpv4()
                    controls.acceptDiscoveredSync(address) { port -> discovery.advertise(port, address) }
                }
                null -> null
            }
    }

    suspend fun runForeground(onExchange: (HouseholdPairingControls.ExchangeResult) -> Unit = {}) {
        var backoff = 5_000L
        while (currentCoroutineContext().isActive && discovery.automaticEnabled.value) {
            val generation = controls.localChangeGeneration.value
            val result = try {
                if (controls.status().state != HouseholdPairingControls.State.ACTIVE) return
                runWindow()
            } catch (_: TimeoutCancellationException) {
                null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (result == null) {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            } else {
                onExchange(result)
                backoff = 5_000L
                // Debounce local changes, with bounded idle reconciliation for remote-only changes.
                delay(1_000L)
                val role = try {
                    controls.automaticRole()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (role != HouseholdPairingControls.AutomaticRole.ACCEPTOR) {
                    withTimeoutOrNull(14_000L) { controls.localChangeGeneration.first { it != generation } }
                }
            }
        }
    }
}
