package dev.jdtech.jellyfin.application.profiles.port

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey

/** Candidate UI boundary. No secret or local URI is exposed except the explicit
 * short-lived invitation shown to the owner. No automatic discovery. */
interface HouseholdPairingControls {
    enum class State { LOCAL_ONLY, ACTIVE, REVOKED }
    data class Status(val state:State,val pending:Int)
    interface Offer:AutoCloseable {
        val code:String
        suspend fun awaitConfirmed()
    }
    suspend fun status():Status
    suspend fun offer(profileId:String,media:HouseholdMediaKey,bindIpv4:String,port:Int):Offer
    suspend fun join(profileId:String,media:HouseholdMediaKey,code:String)
    suspend fun send(host:String,port:Int):Boolean
    suspend fun receive(bindIpv4:String,port:Int)
    data class ExchangeResult(val sent:Boolean,val received:Boolean)
    suspend fun sync(host:String,port:Int):ExchangeResult
    suspend fun acceptSync(bindIpv4:String,port:Int):ExchangeResult
    suspend fun sendPending(host:String,port:Int):Int
    suspend fun receivePending(bindIpv4:String,port:Int):Int
    suspend fun revoke()
}
