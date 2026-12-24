package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Explicit local bindings. Never infer cross-device identity from title or URI. */
@Serializable
data class HouseholdLocalBinding(val key: HouseholdSyncKey,val localProfile: String,val localMedia: HouseholdMediaKey) {
    init {
        require(localProfile.isNotBlank() && localProfile.length<=128)
        require(localMedia.provider=="local-document" && localMedia.item.matches(Regex("[0-9a-f]{64}")) && localMedia.edition.isEmpty())
    }
}

/** Single encrypted transactional snapshot; local bindings and credentials never travel on wire. */
@Serializable
data class HouseholdPairedSnapshot(
    val household: HouseholdProfiles,
    val peer: HouseholdPeerState,
    val bindings: List<HouseholdLocalBinding>,
    val outbox: List<HouseholdPeerUpdate> = emptyList(),
    val sentSequence: Long = 0,
    val preparedPacket: String? = null,
    val lastReceivedDigest: String? = null,
) {
    init {
        require(bindings.size in 1..256 && bindings.map{it.key}.toSet().size==bindings.size)
        require(bindings.map{it.localProfile to it.localMedia}.toSet().size==bindings.size)
        val profiles=bindings.groupBy{it.key.profileId}.mapValues{(_,v)->v.map{it.localProfile}.toSet().single()}
        require(profiles.values.toSet().size==profiles.size)
        require(peer.allowedKeys==bindings.map{it.key}.toSet() && peer.allowedProfiles==profiles.keys)
        require(sentSequence in 0..1_000_000 && outbox.size<=2048)
        require(outbox.all{it.pairingId==peer.pairingId && it.revision.deviceId==peer.localDevice && it.sequence<=sentSequence})
        require(outbox.zipWithNext().all{(a,b)->a.sequence+1==b.sequence})
        require(outbox.isEmpty()||outbox.last().sequence==sentSequence)
        require(preparedPacket==null || (outbox.isNotEmpty() && preparedPacket.length in 40..12000))
        require(lastReceivedDigest==null || (peer.sequence>0 && lastReceivedDigest.matches(Regex("[0-9a-f]{64}"))))
        if(peer.revoked) require(outbox.isEmpty() && preparedPacket==null && lastReceivedDigest==null)
        else require(bindings.all{b->household.profiles.any{it.id==b.localProfile && it.pin==null}})
    }

    /** Existing service writes are serialized with ledger and outbox. A protected or
     * deleted bound profile revokes the entire scope; no new peer write can recreate it. */
    fun localChange(next: HouseholdProfiles, seed: Boolean=false): HouseholdPairedSnapshot {
        if(peer.revoked) return copy(household=next)
        if(bindings.any{b->next.profiles.none{it.id==b.localProfile && it.pin==null}})
            return copy(household=next,peer=peer.copy(revoked=true),outbox=emptyList(),preparedPacket=null,lastReceivedDigest=null)
        var ledger=peer
        var seq=sentSequence
        val pending=outbox.toMutableList()
        fun revision(): HouseholdRevision {
            require(seq<1_000_000 && pending.size<2048){"Rekey or deliver pending updates before further paired writes"}
            seq++
            return HouseholdRevision.next(peer.localDevice,ledger.observedCounter)
        }
        for(b in bindings) {
            val before=household.viewing.firstOrNull{it.profileId==b.localProfile && it.media==b.localMedia}
            val after=next.viewing.firstOrNull{it.profileId==b.localProfile && it.media==b.localMedia}
            // Missing local record is not an implicit remote deletion or reset.
            if(after==null) continue
            val progressChanged=seed || before==null || before.positionMs!=after.positionMs || before.watched!=after.watched
            val favoriteChanged=seed || before==null || before.favorite!=after.favorite
            if(!progressChanged && !favoriteChanged) continue
            val rev=revision()
            val patch=HouseholdViewingPatch(b.key,
                if(progressChanged) HouseholdVersioned(rev,HouseholdProgress(after.positionMs,after.watched)) else null,
                if(favoriteChanged) HouseholdVersioned(rev,after.favorite) else null)
            val old=ledger.viewing.firstOrNull{it.key==b.key}
            val merged=if(old==null)patch else HouseholdSyncMerge.viewing(old,patch)
            ledger=ledger.copy(observedCounter=rev.counter,viewing=ledger.viewing.filterNot{it.key==b.key}+merged)
            pending+=HouseholdPeerUpdate(peer.pairingId,seq,rev,viewing=patch)
        }
        for(b in bindings.distinctBy{it.key.profileId}) {
            val before=household.profiles.single{it.id==b.localProfile}
            val after=next.profiles.single{it.id==b.localProfile}
            if(!seed && before.presentation==after.presentation)continue
            val rev=revision()
            val patch=HouseholdPresentationPatch(b.key.profileId,HouseholdVersioned(rev,after.presentation))
            ledger=ledger.copy(observedCounter=rev.counter,presentations=ledger.presentations.filterNot{it.profileId==patch.profileId}+patch)
            pending+=HouseholdPeerUpdate(peer.pairingId,seq,rev,presentation=patch)
        }
        return copy(household=next,peer=ledger,outbox=pending.toList(),sentSequence=seq)
    }

    /** Apply only a verified next ledger from the envelope within same store transaction.
     * Existing metadata, local grants, credentials and unrelated profiles remain local.
     * A mapped local record is required; no remote creation of media or permissions. */
    fun received(next: HouseholdPeerState): HouseholdPairedSnapshot {
        require(!peer.revoked && !next.revoked && next.pairingId==peer.pairingId &&
            next.localDevice==peer.localDevice && next.peerDevice==peer.peerDevice &&
            next.allowedKeys==peer.allowedKeys && next.allowedProfiles==peer.allowedProfiles &&
            next.sequence==peer.sequence+1 && next.peerCounter>peer.peerCounter)
        var viewing=household.viewing
        var profiles=household.profiles
        for(b in bindings) {
            val old=peer.viewing.firstOrNull{it.key==b.key}
            val updated=next.viewing.firstOrNull{it.key==b.key} ?: continue
            if(old==updated)continue
            require(profiles.any{it.id==b.localProfile && it.pin==null})
            val local=viewing.single{it.profileId==b.localProfile && it.media==b.localMedia}
            val progress=updated.progress?.value
            val replaced=local.copy(positionMs=progress?.positionMs ?: local.positionMs,
                watched=progress?.watched ?: local.watched,favorite=updated.favorite?.value ?: local.favorite)
            viewing=viewing.map{if(it.profileId==b.localProfile && it.media==b.localMedia)replaced else it}
        }
        for(b in bindings.distinctBy{it.key.profileId}) {
            val old=peer.presentations.firstOrNull{it.profileId==b.key.profileId}
            val updated=next.presentations.firstOrNull{it.profileId==b.key.profileId} ?: continue
            if(old==updated)continue
            require(profiles.any{it.id==b.localProfile && it.pin==null})
            profiles=profiles.map{if(it.id==b.localProfile)it.copy(presentation=updated.presentation.value)else it}
        }
        return copy(household=household.copy(profiles=profiles,viewing=viewing),peer=next,lastReceivedDigest=null)
    }

    companion object {
        fun seed(household:HouseholdProfiles,peer:HouseholdPeerState,bindings:List<HouseholdLocalBinding>):HouseholdPairedSnapshot {
            require(peer.sequence==0L && peer.peerCounter==0L && peer.observedCounter==0L &&
                peer.viewing.isEmpty() && peer.presentations.isEmpty() && !peer.revoked)
            require(bindings.all{b->household.viewing.any{it.profileId==b.localProfile && it.media==b.localMedia}})
            return HouseholdPairedSnapshot(household,peer,bindings).localChange(household,seed=true)
        }
    }
}

object HouseholdPairedSnapshotCodec {
    private const val MAX=16*1024*1024-29
    private val json=Json{ignoreUnknownKeys=false;isLenient=false}
    fun encode(value:HouseholdPairedSnapshot):ByteArray=
        json.encodeToString(HouseholdPairedSnapshot.serializer(),value).encodeToByteArray().also{require(it.size in 1..MAX)}
    fun decode(bytes:ByteArray):HouseholdPairedSnapshot {
        require(bytes.size in 1..MAX)
        return json.decodeFromString(HouseholdPairedSnapshot.serializer(),bytes.decodeToString(throwOnInvalidSequence=true))
    }
}
