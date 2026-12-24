package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Experimental replacement adapter for the existing HouseholdProfileService.
 * All profile mutations, peer sequence and outbound updates share one encrypted atomic file.
 * One app-scoped instance only. No transport or implicit migration from old storage. */
class HouseholdPairedStore(file:File,storageKey:ByteArray,private val pairingId:String,
    private val io:CoroutineDispatcher=Dispatchers.IO):HouseholdProfileStore,AutoCloseable {
    private val lock=Any()
    private val disk=HouseholdPairedFile(file,storageKey,pairingId)
    private fun load():HouseholdPairedSnapshot {
        val bytes=disk.read()
        try{return HouseholdPairedSnapshotCodec.decode(bytes).also{require(it.peer.pairingId==pairingId)}}
        finally{bytes.fill(0)}
    }
    private fun persist(value:HouseholdPairedSnapshot,initial:Boolean=false) {
        val bytes=HouseholdPairedSnapshotCodec.encode(value)
        try{if(initial)disk.initialize(bytes)else disk.write(bytes)}
        finally{bytes.fill(0)}
    }
    suspend fun initialize(household:HouseholdProfiles,peer:HouseholdPeerState,bindings:List<HouseholdLocalBinding>)=
        withContext(io){synchronized(lock){
            require(peer.pairingId==pairingId)
            persist(HouseholdPairedSnapshot.seed(household,peer,bindings),true)
        }}
    override suspend fun read():HouseholdProfiles=withContext(io){synchronized(lock){load().household}}
    override suspend fun update(transform:(HouseholdProfiles)->HouseholdProfiles):HouseholdProfiles=
        withContext(io){synchronized(lock){
            val old=load()
            val next=old.localChange(transform(old.household))
            if(next!=old)persist(next)
            next.household
        }}
    suspend fun receive(envelope:HouseholdPeerEnvelope,packet:ByteArray):HouseholdProfiles=
        withContext(io){synchronized(lock){
            val old=load()
            val next=old.received(envelope.receive(old.peer,packet))
            persist(next)
            next.household
        }}
    private fun digest(packet: ByteArray): ByteArray {
        require(packet.size in 30..8221)
        return MessageDigest.getInstance("SHA-256").digest(packet)
    }
    private fun hex(bytes: ByteArray)=bytes.joinToString(""){"%02x".format(it.toInt() and 255)}

    /** Stop-and-wait: persist exact ciphertext before sending; retries reuse it after restart.
     * The caller must never use the legacy seal method for this store's outbound queue. */
    suspend fun prepareNext(envelope: HouseholdPeerEnvelope): ByteArray? = withContext(io){synchronized(lock){
        val old=load()
        envelope.requireScope(old.peer)
        val head=old.outbox.firstOrNull() ?: return@synchronized null
        old.preparedPacket?.let{return@synchronized Base64.getDecoder().decode(it)}
        val packet=envelope.seal(head)
        persist(old.copy(preparedPacket=Base64.getEncoder().encodeToString(packet)))
        packet
    }}

    /** Exact last packet may be acknowledged again but is never applied twice.
     * Only a successful durable write is acknowledged. Earlier or changed packets reject. */
    suspend fun receiveAndAcknowledge(envelope: HouseholdPeerEnvelope,packet: ByteArray): ByteArray =
        withContext(io){synchronized(lock){
            val old=load()
            envelope.requireScope(old.peer)
            val hash=digest(packet)
            val fingerprint=hex(hash)
            if(old.lastReceivedDigest==fingerprint) return@synchronized envelope.deliveryAck(old.peer,hash)
            val next=old.received(envelope.receive(old.peer,packet)).copy(lastReceivedDigest=fingerprint)
            persist(next)
            envelope.deliveryAck(next.peer,hash)
        }}

    /** Remove only the exact authenticated head, not a claimed sequence from the network. */
    suspend fun acknowledgeDelivery(envelope: HouseholdPeerEnvelope,ack: ByteArray): Unit =
        withContext(io){synchronized(lock){
            val old=load()
            envelope.requireScope(old.peer)
            val head=old.outbox.first()
            val packet=Base64.getDecoder().decode(requireNotNull(old.preparedPacket))
            envelope.verifyDeliveryAck(old.peer,head.sequence,digest(packet),ack)
            persist(old.copy(outbox=old.outbox.drop(1),preparedPacket=null))
        }}

    data class SyncStatus(val revoked:Boolean,val pendingCount:Int)
    suspend fun syncStatus():SyncStatus=withContext(io){synchronized(lock){
        val snapshot=load()
        SyncStatus(snapshot.peer.revoked,snapshot.outbox.size)
    }}
    suspend fun pending():List<HouseholdPeerUpdate> = withContext(io){synchronized(lock){load().outbox}}
    suspend fun revoke():Unit=withContext(io){synchronized(lock){
        val old=load()
        if(!old.peer.revoked)persist(old.copy(peer=old.peer.copy(revoked=true),outbox=emptyList(),preparedPacket=null,lastReceivedDigest=null))
    }}
    override fun close(){synchronized(lock){disk.close()}}
}
