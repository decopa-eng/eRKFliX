package dev.jdtech.jellyfin.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.device.TmdbAndroidTokenVault
import java.io.File
import java.security.KeyStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TmdbAndroidTokenVaultInstrumentedTest {
    @Test fun actualCredentialEncryptionRotationTamperAndRevocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = TmdbAndroidTokenVault(context)
        val file = File(context.noBackupFilesDir, "tmdb-token-v1.enc")
        val alias = "erkvision.tmdb.token.v1"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val first = "synthetic-token-0123456789"
        val second = "synthetic-replacement-987654321"
        fun rejects(block: () -> Unit) {
            var rejected = false
            try { block() } catch (_: Exception) { rejected = true }
            assertTrue("operation must reject", rejected)
        }
        check(!file.exists() && !ks.containsAlias(alias))
        try {
            assertNull(vault.read())
            assertFalse(ks.containsAlias(alias))
            rejects { vault.provision("invalid\r\nheader") }
            assertFalse(ks.containsAlias(alias))
            vault.provision(first)
            assertNull(ks.getKey(alias, null).encoded)
            val encrypted = file.readBytes()
            assertEquals(first.length + 29, encrypted.size)
            assertFalse(encrypted.toList().windowed(first.length).any { it == first.encodeToByteArray().toList() })
            assertEquals(first, TmdbAndroidTokenVault(context).read())
            vault.provision(first)
            assertFalse(encrypted.contentEquals(file.readBytes()))
            vault.provision(second)
            assertEquals(second, TmdbAndroidTokenVault(context).read())
            val before = file.readBytes()
            file.writeBytes(before.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() })
            rejects { vault.read() }
            rejects { vault.provision(first) }
            file.writeBytes(before)
            assertEquals(second, vault.read())
            vault.revoke()
            assertNull(vault.read())
            assertFalse(ks.containsAlias(alias))
            file.writeBytes(before)
            rejects { vault.read() }
            rejects { vault.provision(first) }
            vault.revoke()
            vault.provision(first)
            assertEquals(first, vault.read())
            vault.revoke()
            vault.revoke()
            assertNull(vault.read())
        } finally { vault.revoke() }
    }
}
