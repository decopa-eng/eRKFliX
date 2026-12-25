package dev.jdtech.jellyfin.application.profiles.port

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey

/** Candidate UI boundary. No secret or local URI is exposed except the explicit
 * short-lived invitation shown to the owner. No automatic discovery. */
interface HouseholdPairingControls {
    enum class State { LOCAL_ONLY, ACTIVE, REVOKED }
    enum class AutomaticRole { INITIATOR, ACCEPTOR }
    data class Status(val state:State,val pending:Int)
    interface Offer:AutoCloseable {
        val code:String
        suspend fun awaitConfirmed()
    }
    val localChangeGeneration:kotlinx.coroutines.flow.StateFlow<Long>
    suspend fun status():Status
    /** Stable role for future foreground discovery; null when not paired. */
    suspend fun automaticRole():AutomaticRole?
    suspend fun offer(profileId:String,media:HouseholdMediaKey,bindIpv4:String,port:Int):Offer
    suspend fun join(profileId:String,media:HouseholdMediaKey,code:String)
    suspend fun send(host:String,port:Int):Boolean
    suspend fun receive(bindIpv4:String,port:Int)
    data class ExchangeResult(val sent:Int,val received:Int)
    suspend fun sync(host:String,port:Int):ExchangeResult
    /** One authenticated duplex round over an NSD-selected Network socket. Owns and closes socket. */
    suspend fun sync(socket:java.net.Socket):ExchangeResult
    suspend fun acceptSync(bindIpv4:String,port:Int,onListening:suspend()->Unit = {}):ExchangeResult
    /** Bind one OS-assigned port and publish that exact port only after listening. */
    suspend fun acceptDiscoveredSync(bindIpv4:String,onListening:suspend(Int)->Unit):ExchangeResult
    suspend fun sendPending(host:String,port:Int):Int
    suspend fun receivePending(bindIpv4:String,port:Int):Int
    suspend fun revoke()
}
