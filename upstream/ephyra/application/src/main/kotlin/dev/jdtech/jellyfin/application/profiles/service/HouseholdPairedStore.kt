package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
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
    suspend fun pending():List<HouseholdPeerUpdate> = withContext(io){synchronized(lock){load().outbox}}
    suspend fun revoke():Unit=withContext(io){synchronized(lock){
        val old=load()
        if(!old.peer.revoked)persist(old.copy(peer=old.peer.copy(revoked=true),outbox=emptyList()))
    }}
    override fun close(){synchronized(lock){disk.close()}}
}
