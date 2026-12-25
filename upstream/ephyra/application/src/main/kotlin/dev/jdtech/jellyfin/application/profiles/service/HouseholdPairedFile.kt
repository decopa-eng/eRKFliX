package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.StandardCopyOption
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Private, single-instance atomic encrypted file for the paired snapshot.
 * Separate random storage key; full-file rollback and Android durability still require validation. */
internal class HouseholdPairedFile(private val file:File,storageKey:ByteArray,private val pairingId:String):AutoCloseable {
    init {require(storageKey.size==32);HouseholdRevision(1,pairingId)}
    private val key=storageKey.copyOf()
    private val random=SecureRandom()
    private val aad="eRKVision/paired-snapshot/v1/$pairingId".encodeToByteArray()
    private var closed=false
    private var poisoned=false
    private fun ready(){check(!closed && !poisoned)}
    private fun path()=file.absoluteFile.toPath()
    fun initialize(bytes:ByteArray) {
        ready()
        check(Files.notExists(path(),NOFOLLOW_LINKS)){"Paired snapshot already exists or is inaccessible"}
        persist(bytes,true)
    }
    private fun requireRegular() {
        val attrs=Files.readAttributes(path(),BasicFileAttributes::class.java,NOFOLLOW_LINKS)
        check(attrs.isRegularFile){"Invalid paired snapshot file type"}
        require(attrs.size() in 30L..MAX.toLong())
    }
    fun read():ByteArray {
        ready()
        requireRegular()
        val bytes=Files.newInputStream(path(),NOFOLLOW_LINKS).use{input->
            val out=java.io.ByteArrayOutputStream()
            val chunk=ByteArray(8192)
            while(true){val n=input.read(chunk);if(n==-1)break;require(n>0&&out.size()+n<=MAX);out.write(chunk,0,n)}
            out.toByteArray()
        }
        require(bytes.size in 30..MAX && bytes[0]==1.toByte())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        cipher.updateAAD(aad)
        return cipher.doFinal(bytes,13,bytes.size-13)
    }
    fun write(plain:ByteArray) {
        ready()
        requireRegular()
        persist(plain,false)
    }
    private fun persist(plain:ByteArray,initial:Boolean) {
        ready();require(plain.size in 1..MAX-29)
        val nonce=ByteArray(12).also(random::nextBytes)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
        cipher.updateAAD(aad)
        val bytes=byteArrayOf(1)+nonce+cipher.doFinal(plain)
        val target=path();val parent=requireNotNull(target.parent)
        require(Files.isDirectory(parent))
        val pending=Files.createTempFile(parent,".paired-",".pending")
        try {
            FileOutputStream(pending.toFile()).use{it.write(bytes);it.fd.sync()}
            // The app-scoped single writer owns this directory. Recheck the
            // target before publication; a missing or foreign replacement is
            // not a reason to recreate an authoritative archive.
            if(initial) {
                check(Files.notExists(target,NOFOLLOW_LINKS))
                Files.move(pending,target,StandardCopyOption.ATOMIC_MOVE)
            } else {
                requireRegular()
                Files.move(pending,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            }
            FileChannel.open(parent,StandardOpenOption.READ).use{it.force(true)}
        }catch(e:Exception){poisoned=true;throw e}
        finally{Files.deleteIfExists(pending)}
    }
    override fun close(){closed=true;key.fill(0)}
    companion object{private const val MAX=16*1024*1024}
}
