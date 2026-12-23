package dev.jdtech.jellyfin.player.local.engine.mpv

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvTlsTrustTest {
    @Test
    fun `empty trust store is rejected`() {
        assertTrue(runCatching { encodeCaBundle(emptyList()) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `empty anchor is rejected`() {
        assertTrue(runCatching { encodeCaBundle(listOf(byteArrayOf())) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `pem preserves bytes wraps lines and deduplicates`() {
        val bytes = ByteArray(100) { it.toByte() }
        val lines = encodeCaBundle(listOf(bytes, bytes.copyOf())).trimEnd().lines()
        assertEquals("-----BEGIN CERTIFICATE-----", lines.first())
        assertEquals("-----END CERTIFICATE-----", lines.last())
        val payload = lines.subList(1, lines.lastIndex)
        assertTrue(payload.all { it.length <= 64 })
        assertArrayEquals(bytes, Base64.getDecoder().decode(payload.joinToString("")))
    }
}
