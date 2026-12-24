package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdSyncKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Candidate enrollment transcript for two devices with a high-entropy secret
 * transferred by a physically trusted out-of-band channel (not a short PIN).
 * A QR transport and explicit user confirmation on BOTH devices are required
 * before persistence. This is not a LAN discovery protocol or PAKE.
 *
 * Session is single-use in memory. Persistence must atomically enforce unique
 * pairing ID, confirmed local mapping, expiration and revocation. No logging.
 */
class HouseholdEnrollment private constructor(
    private val secret: ByteArray,
    private val pairingId: String,
    private val issuer: String,
    private val joiner: String,
    scope: Set<HouseholdSyncKey>,
    private val expiresAtMs: Long,
    private val clock: () -> Long,
) : AutoCloseable {
    private val scopeDigest: ByteArray
    private var consumed=false
    private var closed=false
    init {
        HouseholdRevision(1,pairingId);HouseholdRevision(1,issuer);HouseholdRevision(1,joiner)
        require(issuer!=joiner && secret.size==32 && scope.size in 1..256)
        val now=clock()
        require(now in 0..Long.MAX_VALUE-300_000 && expiresAtMs in (now+1)..(now+300_000))
        val canonical=scope.sortedWith(compareBy<HouseholdSyncKey>{it.profileId}.thenBy{it.mediaId})
            .joinToString("\n"){it.profileId+"/"+it.mediaId}
        scopeDigest=MessageDigest.getInstance("SHA-256").digest(canonical.encodeToByteArray())
    }
    private fun ready() {
        check(!closed && !consumed)
        require(clock() in 0 until expiresAtMs){"Enrollment expired"}
    }
    private fun transcript(challenge:ByteArray):ByteArray {
        require(challenge.size==32)
        return "eRKVision/enrollment/v1/$pairingId/$issuer/$joiner/$expiresAtMs/".encodeToByteArray()+scopeDigest+challenge
    }
    private fun mac(role:String,challenge:ByteArray):ByteArray {
        val m=Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(secret,"HmacSHA256"))
        return m.doFinal(role.encodeToByteArray()+byteArrayOf(0)+transcript(challenge))
    }

    /** Joiner generates a fresh challenge after explicit local confirmation. */
    @Synchronized
    fun joinProof(challenge:ByteArray,approved:Boolean):ByteArray {
        ready();require(approved)
        return mac("joiner-proof",challenge)
    }

    /** Issuer consumes invitation only after verification and explicit local approval.
     * The result includes the opposite-direction proof and a separate derived wire key.
     * Callers must close the result; it must not be persisted before the confirmed
     * enrollment transaction. */
    @Synchronized
    fun acceptJoin(challenge:ByteArray,proof:ByteArray,approved:Boolean):Accepted {
        ready();require(approved && proof.size==32)
        require(MessageDigest.isEqual(mac("joiner-proof",challenge),proof))
        val accepted=Accepted(mac("issuer-proof",challenge),mac("wire-key",challenge))
        consumed=true
        return accepted
    }

    /** Joiner verifies issuer proof before deriving identical directional wire secret. */
    @Synchronized
    fun finishJoin(challenge:ByteArray,issuerProof:ByteArray,approved:Boolean):ByteArray {
        ready();require(approved && issuerProof.size==32)
        require(MessageDigest.isEqual(mac("issuer-proof",challenge),issuerProof))
        val wire=mac("wire-key",challenge)
        consumed=true
        return wire
    }
    class Accepted internal constructor(val issuerProof:ByteArray,val wire:ByteArray):AutoCloseable {
        override fun close(){wire.fill(0);issuerProof.fill(0)}
    }
    @Synchronized
    override fun close(){closed=true;secret.fill(0)}

    companion object {
        fun newOutOfBandSecret():ByteArray=ByteArray(32).also(SecureRandom()::nextBytes)
        fun newChallenge():ByteArray=ByteArray(32).also(SecureRandom()::nextBytes)
        fun session(secret:ByteArray,pairingId:String,issuer:String,joiner:String,
            scope:Set<HouseholdSyncKey>,expiresAtMs:Long,clock:()->Long=System::currentTimeMillis):HouseholdEnrollment {
            // Copy only after validation, and clear if construction fails.
            val copy=secret.copyOf()
            try{return HouseholdEnrollment(copy,pairingId,issuer,joiner,scope,expiresAtMs,clock)}
            catch(e:Exception){copy.fill(0);throw e}
        }
    }
}
