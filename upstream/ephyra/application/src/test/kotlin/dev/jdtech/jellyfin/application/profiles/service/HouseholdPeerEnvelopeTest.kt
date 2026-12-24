package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.AEADBadTagException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import org.junit.jupiter.api.Test

class HouseholdPeerEnvelopeTest {
    private val a = "00000000-0000-0000-0000-000000000001"
    private val b = "00000000-0000-0000-0000-000000000002"
    private val profile = "00000000-0000-0000-0000-000000000003"
    private val media = "00000000-0000-0000-0000-000000000004"
    private val pairing = "00000000-0000-0000-0000-000000000005"
    private val key = HouseholdSyncKey(profile,media)
    private val secret = ByteArray(32) { it.toByte() }
    private val receiver = HouseholdPeerState(pairing,b,a,setOf(key),setOf(profile))
    private fun update(n: Long = 1, favorite: Boolean = true): HouseholdPeerUpdate {
        val revision = HouseholdRevision(n,a)
        return HouseholdPeerUpdate(pairing,n,revision,viewing =
            HouseholdViewingPatch(key,favorite = HouseholdVersioned(revision,favorite)))
    }

    @Test
    fun encryptedRoundtripAndReplayRejection() {
        HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
            HouseholdPeerEnvelope(secret,pairing,b,a).use { target ->
                val packet = sender.seal(update())
                val secondPacket = sender.seal(update())
                assertFalse(packet.contentEquals(secondPacket))
                assertFalse(packet.decodeToString().contains(profile))
                val next = target.receive(receiver,packet)
                assertEquals(true,next.viewing.single().favorite?.value)
                assertEquals(1L,next.sequence)
                assertFailsWith<IllegalArgumentException> { target.receive(next,secondPacket) }
                assertEquals(false,target.receive(next,sender.seal(update(2,false))).viewing.single().favorite?.value)
            }
        }
    }

    @Test
    fun tamperedNonceCiphertextAndTagFailAuthentication() {
        HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
            HouseholdPeerEnvelope(secret,pairing,b,a).use { target ->
                val packet = sender.seal(update())
                for (i in listOf(1,13,packet.lastIndex)) {
                    val altered = packet.copyOf().apply { this[i] = (this[i].toInt() xor 1).toByte() }
                    assertFailsWith<AEADBadTagException> { target.receive(receiver,altered) }
                }
                assertEquals(0L,receiver.sequence)
            }
        }
    }

    @Test
    fun wrongSecretDirectionAndPairingCannotAuthenticate() {
        HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
            val packet = sender.seal(update())
            HouseholdPeerEnvelope(ByteArray(32){99},pairing,b,a).use { wrong ->
                assertFailsWith<AEADBadTagException> { wrong.receive(receiver,packet) }
            }
            assertFailsWith<AEADBadTagException> {
                sender.receive(receiver.copy(localDevice=a,peerDevice=b),packet)
            }
            HouseholdPeerEnvelope(secret,media,b,a).use { wrong ->
                assertFailsWith<AEADBadTagException> { wrong.receive(receiver.copy(pairingId=media),packet) }
            }
        }
    }

    @Test
    fun revokedAndUnmappedUpdatesDoNotCommit() {
        HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
            HouseholdPeerEnvelope(secret,pairing,b,a).use { target ->
                val packet = sender.seal(update())
                assertFailsWith<IllegalArgumentException> { target.receive(receiver.copy(revoked=true),packet) }
                assertFailsWith<IllegalArgumentException> { target.receive(receiver.copy(allowedKeys=emptySet()),packet) }
                assertEquals(0L,receiver.sequence)
            }
        }
    }

    @Test
    fun boundedEnvelopeAndClosedKeyReject() {
        HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
            assertFailsWith<IllegalArgumentException> { sender.seal(update(HouseholdPeerEnvelope.MAX_SEQUENCE+1)) }
            HouseholdPeerEnvelope(secret,pairing,b,a).use { target ->
                assertFailsWith<IllegalArgumentException> { target.receive(receiver,ByteArray(10)) }
                assertFailsWith<IllegalArgumentException> { target.receive(receiver,ByteArray(9000)) }
                val packet = sender.seal(update()).apply { this[0]=2 }
                assertFailsWith<IllegalArgumentException> { target.receive(receiver,packet) }
                target.close()
                assertFailsWith<IllegalStateException> { target.receive(receiver,sender.seal(update())) }
            }
        }
    }

    @Test
    fun twoIndependentEndpointsExchangeCiphertextOverActualLoopbackTcp() {
        val loopback = InetAddress.getLoopbackAddress()
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0,1,loopback).use { server ->
                server.soTimeout = 5000
                val result = executor.submit<HouseholdPeerState> {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val input = DataInputStream(socket.getInputStream())
                        val n = input.readInt()
                        require(n in 30..8221)
                        val packet = ByteArray(n)
                        input.readFully(packet)
                        HouseholdPeerEnvelope(secret,pairing,b,a).use { it.receive(receiver,packet) }
                    }
                }
                Socket(loopback,server.localPort).use { socket ->
                    HouseholdPeerEnvelope(secret,pairing,a,b).use { sender ->
                        val packet = sender.seal(update())
                        DataOutputStream(socket.getOutputStream()).apply {
                            writeInt(packet.size)
                            write(packet)
                            flush()
                        }
                    }
                }
                val received = result.get(10,TimeUnit.SECONDS)
                assertEquals(true,received.viewing.single().favorite?.value)
                assertEquals(1L,received.sequence)
            }
        } finally { executor.shutdownNow() }
    }
}
