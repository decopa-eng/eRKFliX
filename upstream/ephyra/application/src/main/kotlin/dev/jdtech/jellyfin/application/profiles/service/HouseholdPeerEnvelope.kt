package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdPeerState
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdPeerUpdate
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdPeerUpdateCodec
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.security.SecureRandom
import java.security.MessageDigest
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pair-scoped authenticated encryption for an already provisioned 256-bit random
 * secret. No password-derived key, key exchange, public listener or trust-on-first-use.
 * Pair/device IDs and direction are authenticated; distinct directional keys.
 * Random 96-bit GCM nonce; limit per-direction key lifetime to 1M messages.
 * Neither wire contents nor secret are logged or persisted by this class.
 */
class HouseholdPeerEnvelope(
    secret: ByteArray,
    private val pairingId: String,
    private val localDevice: String,
    private val peerDevice: String,
) : AutoCloseable {
    private val random = SecureRandom()
    private val sendKey: ByteArray
    private val receiveKey: ByteArray
    private val ackSendKey: ByteArray
    private val ackReceiveKey: ByteArray
    private var closed = false

    init {
        require(secret.size == 32 && localDevice != peerDevice)
        HouseholdRevision(1,pairingId)
        HouseholdRevision(1,localDevice)
        HouseholdRevision(1,peerDevice)
        sendKey = derive(secret, localDevice, peerDevice)
        receiveKey = derive(secret, peerDevice, localDevice)
        ackSendKey = derive(secret, localDevice, peerDevice, true)
        ackReceiveKey = derive(secret, peerDevice, localDevice, true)
    }

    private fun context(from: String, to: String) =
        "eRKVision/household-sync/v1/$pairingId/$from/$to".encodeToByteArray()

    private fun derive(secret: ByteArray, from: String, to: String, ack: Boolean = false): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret,"HmacSHA256"))
        return mac.doFinal(if (ack) "eRKVision/household-ack/v1/$pairingId/$from/$to".encodeToByteArray() else context(from,to))
    }

    @Synchronized
    fun seal(update: HouseholdPeerUpdate): ByteArray {
        check(!closed)
        require(update.pairingId == pairingId && update.revision.deviceId == localDevice)
        require(update.sequence in 1..MAX_SEQUENCE)
        val nonce = ByteArray(12).also(random::nextBytes)
        val data = HouseholdPeerUpdateCodec.encode(update)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(sendKey,"AES"),GCMParameterSpec(128,nonce))
            cipher.updateAAD(context(localDevice,peerDevice))
            return byteArrayOf(1) + nonce + cipher.doFinal(data)
        } finally { data.fill(0) }
    }

    /** Returns a new immutable state only after authentication, strict decoding and
     * receiver acceptance. Caller must atomically commit before acknowledging.
     * Duplicate packets fail closed; an authenticated durable ack/outbox is still required.
     */
    @Synchronized
    fun receive(state: HouseholdPeerState, envelope: ByteArray): HouseholdPeerState {
        check(!closed)
        require(!state.revoked && state.pairingId == pairingId &&
            state.localDevice == localDevice && state.peerDevice == peerDevice)
        require(envelope.size in 30..(1+12+16+HouseholdPeerUpdateCodec.MAX_BYTES) && envelope[0] == 1.toByte())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(receiveKey,"AES"),
            GCMParameterSpec(128,envelope.copyOfRange(1,13)))
        cipher.updateAAD(context(peerDevice,localDevice))
        val data = cipher.doFinal(envelope,13,envelope.size-13)
        try {
            val update = HouseholdPeerUpdateCodec.decode(data)
            require(update.sequence in 1..MAX_SEQUENCE)
            return state.receive(peerDevice,update)
        } finally { data.fill(0) }
    }

    @Synchronized
    internal fun requireScope(state: HouseholdPeerState) {
        check(!closed)
        require(!state.revoked && state.pairingId==pairingId &&
            state.localDevice==localDevice && state.peerDevice==peerDevice)
    }

    private fun ackBody(sequence: Long, digest: ByteArray): ByteArray {
        require(sequence in 1..MAX_SEQUENCE && digest.size==32)
        return ByteBuffer.allocate(41).put(1.toByte()).putLong(sequence).put(digest).array()
    }
    private fun tag(key: ByteArray,body: ByteArray): ByteArray {
        val mac=Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key,"HmacSHA256"))
        return mac.doFinal(body)
    }
    /** Called only after a committed receiver transaction, or exact committed packet replay. */
    @Synchronized
    internal fun deliveryAck(state: HouseholdPeerState,digest: ByteArray): ByteArray {
        requireScope(state)
        val body=ackBody(state.sequence,digest)
        return body+tag(ackSendKey,body)
    }
    @Synchronized
    internal fun verifyDeliveryAck(state: HouseholdPeerState,sequence: Long,digest: ByteArray,ack: ByteArray) {
        requireScope(state)
        require(ack.size==73)
        val expected=ackBody(sequence,digest)
        require(MessageDigest.isEqual(expected,ack.copyOfRange(0,41)) &&
            MessageDigest.isEqual(tag(ackReceiveKey,expected),ack.copyOfRange(41,73))){"Invalid delivery acknowledgement"}
    }

    @Synchronized
    override fun close() {
        closed = true
        sendKey.fill(0)
        receiveKey.fill(0)
        ackSendKey.fill(0)
        ackReceiveKey.fill(0)
    }

    companion object {
        const val MAX_SEQUENCE = 1_000_000L
    }
}
