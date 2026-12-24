package dev.jdtech.jellyfin.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Candidate Android key vault. App-scoped single instance, explicit pairing
 * consent before create. Non-exportable AES wrapping key; random disk key
 * and pre-provisioned wire secret are wrapped separately from profile data.
 * No backup, logging, automatic regeneration, or network use.
 */
class HouseholdAndroidKeyVault(context:Context) {
    private val root=File(context.noBackupFilesDir,"household-pair-keys")
    private val random=SecureRandom()
    private val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private val lock=Any()

    class Secrets internal constructor(val wire:ByteArray,val disk:ByteArray):AutoCloseable {
        override fun close(){wire.fill(0);disk.fill(0)}
    }

    private fun alias(pairing:String):String {
        HouseholdRevision(1,pairing)
        return "erkvision.household.wrap.v1."+pairing
    }
    private fun aad(pairing:String,local:String,peer:String):ByteArray {
        HouseholdRevision(1,local);HouseholdRevision(1,peer);require(local!=peer)
        return "eRKVision/household-key-v1/$pairing/$local/$peer".encodeToByteArray()
    }
    private fun file(pairing:String)=File(root,alias(pairing)+".enc")

    /** A separate disk key is generated once. A crash may leave an orphan
     * alias; fail closed and require explicit cleanup/new pairing, not reset. */
    fun create(pairing:String,local:String,peer:String,wire:ByteArray):Unit=synchronized(lock){
        require(wire.size==32)
        val name=alias(pairing)
        val context=aad(pairing,local,peer)
        val target=file(pairing)
        require(root.isDirectory||root.mkdirs())
        check(Files.notExists(target.toPath())&&!store.containsAlias(name))
        val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        val key=generator.generateKey()
        val plain=ByteArray(64)
        val disk=ByteArray(32).also(random::nextBytes)
        try {
            wire.copyInto(plain);disk.copyInto(plain,32)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key)
            require(cipher.iv.size==12)
            cipher.updateAAD(context)
            val bytes=byteArrayOf(1)+cipher.iv+cipher.doFinal(plain)
            require(bytes.size==93)
            val pending=Files.createTempFile(root.toPath(),".key-",".pending")
            try {
                FileOutputStream(pending.toFile()).use{it.write(bytes);it.fd.sync()}
                Files.move(pending,target.toPath(),StandardCopyOption.ATOMIC_MOVE)
                // Test on actual Android; durability still does not prevent
                // malicious rollback of the full app-private data directory.
                val fd=android.system.Os.open(root.absolutePath,android.system.OsConstants.O_RDONLY,0)
                try{
                    require(android.system.OsConstants.S_ISDIR(android.system.Os.fstat(fd).st_mode))
                    android.system.Os.fsync(fd)
                }finally{android.system.Os.close(fd)}
            }finally{Files.deleteIfExists(pending)}
        }finally{plain.fill(0);disk.fill(0)}
    }

    fun open(pairing:String,local:String,peer:String):Secrets=synchronized(lock){
        val name=alias(pairing)
        val context=aad(pairing,local,peer)
        val target=file(pairing)
        check(store.containsAlias(name)){"Missing pairing key"}
        require(target.isFile&&target.length()==93L)
        val bytes=target.inputStream().use{input->
            val data=ByteArray(93)
            java.io.DataInputStream(input).readFully(data)
            require(input.read()==-1)
            data
        }
        require(bytes[0]==1.toByte())
        val key=store.getKey(name,null) as? SecretKey ?: error("Missing pairing key")
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        cipher.updateAAD(context)
        val plain=cipher.doFinal(bytes,13,80)
        try{require(plain.size==64);Secrets(plain.copyOfRange(0,32),plain.copyOfRange(32,64))}
        finally{plain.fill(0)}
    }

    /** Called only after durable peer revocation and shutdown of live sessions.
     * Delete the wrapping key first: surviving ciphertext cannot be opened. */
    fun destroyRevoked(pairing:String):Unit=synchronized(lock){
        val name=alias(pairing)
        if(store.containsAlias(name))store.deleteEntry(name)
        check(!store.containsAlias(name))
        Files.deleteIfExists(file(pairing).toPath())
    }
}
