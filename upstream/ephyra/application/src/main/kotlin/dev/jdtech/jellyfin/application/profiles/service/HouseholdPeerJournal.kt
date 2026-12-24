package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdPeerState
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json

/** Candidate single-process, private-directory receiver journal. Stores only
 * sync state, not household credentials, OS grants or raw media paths.
 * A separately provisioned storage key is required (not the wire secret).
 * No fallback to empty on corruption/missing file. Not an anti-rollback
 * trust anchor against replacing the entire authenticated file.
 */
class HouseholdPeerJournal(private val file: File, storageKey: ByteArray,
    private val pairingId: String) : AutoCloseable {
    init {
        require(storageKey.size == 32)
        HouseholdRevision(1,pairingId)
    }
    private val key=storageKey.copyOf()
    private val random=SecureRandom()
    private val json=Json { ignoreUnknownKeys=false; isLenient=false }
    private var closed=false
    private var poisoned=false
    private val aad="eRKVision/peer-journal/v1/$pairingId".encodeToByteArray()
    private fun checkReady() { check(!closed && !poisoned) }
    private fun path()=file.absoluteFile.toPath()

    @Synchronized
    fun initialize(initial: HouseholdPeerState) {
        checkReady()
        require(initial.pairingId==pairingId && initial.sequence==0L && !initial.revoked)
        check(Files.notExists(path())) { "Journal already exists or inaccessible" }
        persist(initial)
    }

    @Synchronized
    fun read(): HouseholdPeerState {
        checkReady()
        val size=Files.size(path())
        require(size in 30L..MAX_BYTES.toLong())
        val bytes=Files.newInputStream(path()).use { input ->
            val out=java.io.ByteArrayOutputStream()
            val chunk=ByteArray(8192)
            while(true) {
                val n=input.read(chunk)
                if(n==-1) break
                require(n>0 && out.size()+n<=MAX_BYTES)
                out.write(chunk,0,n)
            }
            out.toByteArray()
        }
        require(bytes.size in 30..MAX_BYTES && bytes[0]==1.toByte())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        cipher.updateAAD(aad)
        val plain=cipher.doFinal(bytes,13,bytes.size-13)
        try {
            return json.decodeFromString(HouseholdPeerState.serializer(),plain.decodeToString(throwOnInvalidSequence=true))
                .also {require(it.pairingId==pairingId)}
        } finally {plain.fill(0)}
    }

    /** Return only after the new state is persisted. No external side effects,
     * acknowledgements or actual household store writes are performed here. */
    @Synchronized
    fun receive(envelope: HouseholdPeerEnvelope,packet: ByteArray): HouseholdPeerState {
        val next=envelope.receive(read(),packet)
        persist(next)
        return next
    }

    @Synchronized
    fun revoke(): HouseholdPeerState {
        val next=read().copy(revoked=true)
        persist(next)
        return next
    }

    private fun persist(state: HouseholdPeerState) {
        val plain=json.encodeToString(HouseholdPeerState.serializer(),state).encodeToByteArray()
        val bytes=try {
            require(plain.size in 1..MAX_BYTES-29)
            val nonce=ByteArray(12).also(random::nextBytes)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
            cipher.updateAAD(aad)
            byteArrayOf(1)+nonce+cipher.doFinal(plain)
        } finally {plain.fill(0)}
        val target=path()
        val parent=requireNotNull(target.parent)
        // Caller owns an existing private directory. Do not create a public path.
        require(Files.isDirectory(parent))
        val pending=Files.createTempFile(parent,".peer-",".pending")
        try {
            FileOutputStream(pending.toFile()).use {it.write(bytes);it.fd.sync()}
            Files.move(pending,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            // POSIX host evidence only: Android directory fsync must be verified.
            FileChannel.open(parent,StandardOpenOption.READ).use {it.force(true)}
        } catch(e:Exception) {
            // A rename may already have succeeded. Do not acknowledge an ambiguous commit.
            poisoned=true
            throw e
        } finally {Files.deleteIfExists(pending)}
    }

    @Synchronized
    override fun close() {closed=true;key.fill(0)}
    companion object {private const val MAX_BYTES=16*1024*1024}
}
