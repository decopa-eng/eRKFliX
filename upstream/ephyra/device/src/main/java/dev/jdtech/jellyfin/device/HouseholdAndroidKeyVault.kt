package dev.jdtech.jellyfin.device

import dev.jdtech.jellyfin.application.profiles.port.HouseholdKeyVault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Candidate app-scoped vault. Separate non-exportable wrapping keys for
 * network and local data. Revoking network access never destroys the only
 * key to the local profile archive. No automatic recreation or backup. */
class HouseholdAndroidKeyVault(context:Context):HouseholdKeyVault {
    private val root=File(context.noBackupFilesDir,"household-pair-keys")
    private val random=SecureRandom()
    private val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    // Serialize all vault instances in this app process, including revocation.
    private companion object { val lock=Any() }
    class Secrets internal constructor(val wire:ByteArray,val disk:ByteArray):AutoCloseable {
        override fun close(){wire.fill(0);disk.fill(0)}
    }

    private fun alias(pairing:String,kind:String):String {
        HouseholdRevision(1,pairing)
        require(kind=="wire" || kind=="disk")
        return "erkvision.household.wrap.v2."+kind+"."+pairing
    }
    private fun aad(pairing:String,local:String,peer:String,kind:String):ByteArray {
        HouseholdRevision(1,local);HouseholdRevision(1,peer);require(local!=peer)
        return "eRKVision/household-key-v2/$kind/$pairing/$local/$peer".encodeToByteArray()
    }
    private fun file(pairing:String,kind:String)=File(root,alias(pairing,kind)+".enc")
    private fun attributes(file:File):BasicFileAttributes? =
        try { Files.readAttributes(file.toPath(),BasicFileAttributes::class.java,NOFOLLOW_LINKS) }
        catch(_:NoSuchFileException){null}
    private fun requireRoot(create:Boolean=false) {
        if(create && attributes(root)==null) Files.createDirectory(root.toPath())
        check(attributes(root)?.isDirectory==true){"Invalid key vault directory"}
    }
    private fun syncDirectory() {
        requireRoot()
        val fd=android.system.Os.open(root.absolutePath,android.system.OsConstants.O_RDONLY,0)
        try {
            require(android.system.OsConstants.S_ISDIR(android.system.Os.fstat(fd).st_mode))
            android.system.Os.fsync(fd)
        } finally {android.system.Os.close(fd)}
    }
    private fun wrap(pairing:String,local:String,peer:String,kind:String,plain:ByteArray) {
        requireRoot()
        val name=alias(pairing,kind)
        check(attributes(file(pairing,kind))==null && !store.containsAlias(name))
        val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        val key=generator.generateKey()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        require(cipher.iv.size==12)
        cipher.updateAAD(aad(pairing,local,peer,kind))
        val bytes=byteArrayOf(2)+cipher.iv+cipher.doFinal(plain)
        require(bytes.size==61)
        val pending=Files.createTempFile(root.toPath(),".key-",".pending")
        try {
            FileOutputStream(pending.toFile()).use{it.write(bytes);it.fd.sync()}
            requireRoot()
            check(attributes(file(pairing,kind))==null)
            Files.move(pending,file(pairing,kind).toPath(),StandardCopyOption.ATOMIC_MOVE)
            syncDirectory()
        } finally {Files.deleteIfExists(pending)}
    }
    private fun unwrap(pairing:String,local:String,peer:String,kind:String):ByteArray {
        val name=alias(pairing,kind)
        val target=file(pairing,kind)
        check(store.containsAlias(name)){"Missing key"}
        requireRoot()
        val attrs=attributes(target)
        require(attrs!=null && attrs.isRegularFile && attrs.size()==61L)
        val bytes=Files.newInputStream(target.toPath(),NOFOLLOW_LINKS).use{input->
            val data=ByteArray(61)
            java.io.DataInputStream(input).readFully(data)
            require(input.read()==-1)
            data
        }
        require(bytes[0]==2.toByte())
        val key=store.getKey(name,null) as? SecretKey ?: error("Missing key")
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        cipher.updateAAD(aad(pairing,local,peer,kind))
        return cipher.doFinal(bytes,13,48).also{require(it.size==32)}
    }

    /** Only a fresh, explicitly approved pairing ID. A partially created
     * record is not silently repaired or reused. Disk wrapping precedes wire. */
    override fun create(pairing:String,local:String,peer:String,wire:ByteArray):Unit=synchronized(lock){
        require(wire.size==32)
        aad(pairing,local,peer,"disk")
        requireRoot(create=true)
        for(kind in listOf("disk","wire"))
            check(attributes(file(pairing,kind))==null&&!store.containsAlias(alias(pairing,kind)))
        // Reject the abandoned, never-admitted v1 format rather than overwrite it.
        val old="erkvision.household.wrap.v1."+pairing
        check(!store.containsAlias(old)&&attributes(File(root,old+".enc"))==null)
        val disk=ByteArray(32).also(random::nextBytes)
        try {
            wrap(pairing,local,peer,"disk",disk)
            wrap(pairing,local,peer,"wire",wire)
        } finally {disk.fill(0)}
    }
    fun open(pairing:String,local:String,peer:String):Secrets=synchronized(lock){
        val wire=unwrap(pairing,local,peer,"wire")
        try {Secrets(wire,unwrap(pairing,local,peer,"disk"))}
        catch(e:Exception){wire.fill(0);throw e}
    }
    /** Caller must enforce committed pairing state; opens no disk secret. */
    override fun openWire(pairing:String,local:String,peer:String):ByteArray=synchronized(lock){
        unwrap(pairing,local,peer,"wire")
    }
    /** Local read after a durable revoked state, never an authorization to
     * recreate the wire key. Caller owns and clears the returned bytes. */
    override fun openDisk(pairing:String,local:String,peer:String):ByteArray=synchronized(lock){
        unwrap(pairing,local,peer,"disk")
    }

    /** Call only after durable store revocation and closing all live envelopes.
     * Delete only network wrapping key. The retained disk key is required to
     * keep local data readable, including after process restart. */
    override fun destroyRevoked(pairing:String):Unit=synchronized(lock){
        val name=alias(pairing,"wire")
        if(store.containsAlias(name))store.deleteEntry(name)
        check(!store.containsAlias(name))
        // Revoke the network alias first even if its file is malformed.
        // Never follow or remove a foreign file/directory as recovery.
        if(attributes(root)!=null) {
            requireRoot()
            val target=file(pairing,"wire")
            val attrs=attributes(target)
            if(attrs!=null) {
                check(attrs.isRegularFile){"Invalid revoked wire key file type"}
                if(Files.deleteIfExists(target.toPath()))syncDirectory()
            }
        }
    }
}
