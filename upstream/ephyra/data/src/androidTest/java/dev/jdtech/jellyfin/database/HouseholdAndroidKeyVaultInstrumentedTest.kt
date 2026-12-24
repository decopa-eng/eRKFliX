package dev.jdtech.jellyfin.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HouseholdAndroidKeyVaultInstrumentedTest {
    @Test fun actualKeystoreWrappingReopenWrongScopeAndRevocation() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val pair=UUID.randomUUID().toString()
        val local=UUID.randomUUID().toString()
        val peer=UUID.randomUUID().toString()
        val wire=ByteArray(32){(it+17).toByte()}
        val vault=HouseholdAndroidKeyVault(context)
        val alias="erkvision.household.wrap.v1."+pair
        val file=File(context.noBackupFilesDir,"household-pair-keys/"+alias+".enc")
        fun rejects(block:()->Unit) {
            var rejected=false
            try{block()}catch(_:Exception){rejected=true}
            assertTrue("operation must reject",rejected)
        }
        try {
            rejects{vault.open(pair,local,peer).close()}
            vault.create(pair,local,peer,wire)
            val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
            assertNull(ks.getKey(alias,null).encoded)
            assertEquals(93L,file.length())
            val before=file.readBytes()
            lateinit var expectedDisk:ByteArray
            vault.open(pair,local,peer).use{
                assertArrayEquals(wire,it.wire)
                assertFalse(wire.contentEquals(it.disk))
                expectedDisk=it.disk.copyOf()
            }
            val reopened=HouseholdAndroidKeyVault(context)
            reopened.open(pair,local,peer).use{assertArrayEquals(expectedDisk,it.disk)}
            expectedDisk.fill(0)
            rejects{reopened.create(pair,local,peer,wire)}
            rejects{reopened.open(pair,peer,local).close()}
            assertArrayEquals(before,file.readBytes())
            file.writeBytes(before.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()})
            rejects{reopened.open(pair,local,peer).close()}
            file.writeBytes(before)
            reopened.destroyRevoked(pair)
            assertFalse(file.exists())
            assertFalse(KeyStore.getInstance("AndroidKeyStore").apply{load(null)}.containsAlias(alias))
            file.writeBytes(before)
            rejects{HouseholdAndroidKeyVault(context).open(pair,local,peer).close()}
        }finally{vault.destroyRevoked(pair);wire.fill(0)}
    }
}
