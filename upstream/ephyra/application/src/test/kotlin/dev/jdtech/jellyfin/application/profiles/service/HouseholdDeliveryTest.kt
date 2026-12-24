package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdDeliveryTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pair="00000000-0000-0000-0000-000000000005"
    private val key=HouseholdSyncKey(p,m)
    private val media=HouseholdMediaKey("local-document","a".repeat(64))
    private val wire=ByteArray(32){it.toByte()}
    private fun disk(n:Int)=ByteArray(32){(it+n).toByte()}
    private fun state(local:String)=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
        viewing=listOf(HouseholdViewingState(local,media)))
    private suspend fun init(store:HouseholdPairedStore,local:String,remote:String) {
        store.initialize(state(local),HouseholdPeerState(pair,local,remote,setOf(key),setOf(p)),listOf(HouseholdLocalBinding(key,local,media)))
    }
    private fun files(block:suspend(File,File)->Unit)=runBlocking {
        val dir=Files.createTempDirectory("delivery-test").toFile()
        try{block(File(dir,"a.enc"),File(dir,"b.enc"))}finally{dir.deleteRecursively()}
    }

    @Test fun lostAckAndRestartReuseExactPacketWithoutDoubleApply()=files{fa,fb->
        lateinit var packet:ByteArray
        lateinit var ack:ByteArray
        HouseholdPairedStore(fa,disk(40),pair).use{sa->
            HouseholdPairedStore(fb,disk(80),pair).use{sb->
                init(sa,a,b);init(sb,b,a)
                HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                    HouseholdPeerEnvelope(wire,pair,b,a).use{eb->
                        packet=requireNotNull(sa.prepareNext(ea))
                        ack=sb.receiveAndAcknowledge(eb,packet)
                        assertEquals(2,sa.pending().size)
                    }
                }
            }
        }
        HouseholdPairedStore(fa,disk(40),pair).use{sa->
            HouseholdPairedStore(fb,disk(80),pair).use{sb->
                HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                    HouseholdPeerEnvelope(wire,pair,b,a).use{eb->
                        assertContentEquals(packet,sa.prepareNext(ea))
                        val before=fb.readBytes()
                        assertContentEquals(ack,sb.receiveAndAcknowledge(eb,packet))
                        assertContentEquals(before,fb.readBytes())
                        sa.acknowledgeDelivery(ea,ack)
                        assertEquals(1,sa.pending().size)
                        val next=requireNotNull(sa.prepareNext(ea))
                        assertFalse(packet.contentEquals(next))
                        val nextAck=sb.receiveAndAcknowledge(eb,next)
                        sa.acknowledgeDelivery(ea,nextAck)
                        assertNull(sa.prepareNext(ea))
                        assertFailsWith<IllegalArgumentException>{sb.receiveAndAcknowledge(eb,packet)}
                    }
                }
            }
        }
    }

    @Test fun alteredAckAndWrongDirectionCannotDeleteQueue()=files{fa,fb->
        HouseholdPairedStore(fa,disk(40),pair).use{sa->
            HouseholdPairedStore(fb,disk(80),pair).use{sb->
                init(sa,a,b);init(sb,b,a)
                HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                    HouseholdPeerEnvelope(wire,pair,b,a).use{eb->
                        val packet=requireNotNull(sa.prepareNext(ea))
                        val ack=sb.receiveAndAcknowledge(eb,packet)
                        val before=fa.readBytes()
                        for(i in listOf(0,8,9,72)) {
                            val bad=ack.copyOf().apply{this[i]=(this[i].toInt() xor 1).toByte()}
                            assertFailsWith<IllegalArgumentException>{sa.acknowledgeDelivery(ea,bad)}
                        }
                        assertFailsWith<IllegalArgumentException>{sa.acknowledgeDelivery(eb,ack)}
                        assertContentEquals(before,fa.readBytes())
                        sa.acknowledgeDelivery(ea,ack)
                        requireNotNull(sa.prepareNext(ea))
                        assertFailsWith<IllegalArgumentException>{sa.acknowledgeDelivery(ea,ack)}
                    }
                }
            }
        }
    }

    @Test fun revokedReceiverCannotAcknowledgePreviouslyCommittedPacket()=files{fa,fb->
        HouseholdPairedStore(fa,disk(40),pair).use{sa->
            HouseholdPairedStore(fb,disk(80),pair).use{sb->
                init(sa,a,b);init(sb,b,a)
                HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                    HouseholdPeerEnvelope(wire,pair,b,a).use{eb->
                        val packet=requireNotNull(sa.prepareNext(ea))
                        sb.receiveAndAcknowledge(eb,packet)
                        sb.revoke()
                        assertFailsWith<IllegalArgumentException>{sb.receiveAndAcknowledge(eb,packet)}
                        sa.revoke()
                        assertFailsWith<IllegalArgumentException>{sa.prepareNext(ea)}
                    }
                }
            }
        }
    }
}
