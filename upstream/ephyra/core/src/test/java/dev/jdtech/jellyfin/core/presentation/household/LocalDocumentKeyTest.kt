package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDocumentKeyTest {
    @Test
    fun stableAndScopedWithoutRawUri() {
        val uri = "content://example.documents/document/private-file"
        val first = localDocumentKey(uri)
        assertEquals(first, localDocumentKey(uri))
        assertEquals("local-document", first.provider)
        assertTrue(first.item.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(first, localDocumentKey(uri + "2"))
    }
}
