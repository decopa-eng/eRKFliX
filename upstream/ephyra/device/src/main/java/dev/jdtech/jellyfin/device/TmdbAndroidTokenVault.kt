package dev.jdtech.jellyfin.device

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-local TMDB credential, never included in profile archives or sync.
 * Only the ordinary app process owns this vault. No implicit enrollment.
 * Call from an I/O dispatcher; the API client must invalidate its session
 * after every explicit provision/revoke operation, including same-token writes.
 */
class TmdbAndroidTokenVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "tmdb-token-v1.enc"))
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun valid(value: String) = value.length in 1..4096 && value.all { it.code in 33..126 }

    fun read(): String? = synchronized(lock) {
        val encrypted = try {
            file.openRead().use { input ->
                val length = input.channel.size()
                check(length in 30L..4125L)
                ByteArray(length.toInt()).also {
                    DataInputStream(input).readFully(it)
                    check(input.read() == -1)
                }
            }
        } catch (_: FileNotFoundException) {
            // An orphaned alias is never an enrolled credential.
            return@synchronized null
        }
        check(encrypted[0] == 1.toByte())
        val key = store().getKey(ALIAS, null) as? SecretKey
            ?: error("TMDB credential key unavailable")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encrypted.copyOfRange(1, 13)))
        cipher.updateAAD(AAD)
        val plain = cipher.doFinal(encrypted, 13, encrypted.size - 13)
        try {
            plain.decodeToString(throwOnInvalidSequence = true).also { check(valid(it)) }
        } finally { plain.fill(0) }
    }

    /** Explicit user action only. Refuse to overwrite unrecoverable records;
     * the user must first explicitly revoke before fresh provision. */
    fun provision(token: String): Unit = synchronized(lock) {
        require(valid(token)) { "Invalid TMDB credential" }
        val existing = read()
        val ks = store()
        val key = if (ks.containsAlias(ALIAS)) {
            check(existing != null) { "Revoke incomplete TMDB enrollment first" }
            ks.getKey(ALIAS, null) as? SecretKey ?: error("TMDB credential key unavailable")
        } else {
            check(existing == null)
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true).build())
            }.generateKey()
        }
        val plain = token.encodeToByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            check(cipher.iv.size == 12)
            cipher.updateAAD(AAD)
            val encoded = byteArrayOf(1) + cipher.iv + cipher.doFinal(plain)
            val output = file.startWrite()
            try {
                output.write(encoded)
                file.finishWrite(output)
            } catch (e: Exception) {
                file.failWrite(output)
                throw e
            }
            // AtomicFile can log some I/O failures instead of throwing.
            check(read() == token) { "TMDB credential persistence failed" }
        } finally { plain.fill(0) }
    }

    /** Destroy the credential key first, so even a surviving old ciphertext
     * cannot be reopened. Local media and household keys are unaffected. */
    fun revoke(): Unit = synchronized(lock) {
        val ks = store()
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        check(!ks.containsAlias(ALIAS))
        file.delete()
        check(!file.baseFile.exists() &&
            !File(file.baseFile.path + ".bak").exists() &&
            !File(file.baseFile.path + ".new").exists())
    }

    private companion object {
        val lock = Any()
        const val ALIAS = "erkvision.tmdb.token.v1"
        val AAD = "eRKVision/TMDB/read-token/v1".encodeToByteArray()
    }
}
