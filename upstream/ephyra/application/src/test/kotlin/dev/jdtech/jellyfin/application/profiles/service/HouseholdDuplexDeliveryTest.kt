package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdDuplexDeliveryTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val pair="00000000-0000-0000-0000-000000000003"
    private val key=HouseholdSyncKey("00000000-0000-0000-0000-000000000004","00000000-0000-0000-0000-000000000005")
    private val ma=HouseholdMediaKey("local-document","a".repeat(64))
    private val mb=HouseholdMediaKey("local-document","b".repeat(64))
    private val secret=ByteArray(32){it.toByte()}
    private val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private suspend fun init(store:HouseholdPairedStore,local:String,peer:String,media:HouseholdMediaKey) {
        val state=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        store.initialize(state,HouseholdPeerState(pair,local,peer,setOf(key),setOf(key.profileId)),
            listOf(HouseholdLocalBinding(key,local,media)))
    }
    private fun fixture(block:suspend(HouseholdPairedStore,HouseholdPairedStore)->Unit)=runBlocking {
        val dir=Files.createTempDirectory("household-duplex").toFile()
        try {
            HouseholdPairedStore(File(dir,"a.enc"),ByteArray(32){(it+32).toByte()},pair).use{sa->
                HouseholdPairedStore(File(dir,"b.enc"),ByteArray(32){(it+64).toByte()},pair).use{sb->
                    init(sa,a,b,ma);init(sb,b,a,mb);block(sa,sb)
                }
            }
        }finally{dir.deleteRecursively()}
    }
    private suspend fun round(da:HouseholdDuplexDelivery,db:HouseholdDuplexDelivery)=coroutineScope {
        ServerSocket(0,1,loop).use{server->
            server.soTimeout=7000
            val response=async(Dispatchers.IO){db.respond(server.accept())}
            val request=da.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))
            request to response.await()
        }
    }
    @Test fun actualOneConnectionCarriesBothIndependentUpdates()=fixture{sa,sb->
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                repeat(2){val result=round(da,db);assertTrue(result.first.sent&&result.first.received&&result.second.sent&&result.second.received)}
                HouseholdProfileService(sa).recordPlayback(a,ma,32100,false)
                HouseholdProfileService(sb).setFavorite(b,mb,true)
                assertEquals(HouseholdDuplexDelivery.Result(true,true),round(da,db).first)
                assertEquals(32100L,sb.read().viewing.single().positionMs)
                assertTrue(sa.read().viewing.single().favorite)
                assertEquals(ma,sa.read().viewing.single().media)
                assertEquals(mb,sb.read().viewing.single().media)
                assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
                val empty=round(da,db)
                assertEquals(HouseholdDuplexDelivery.Result(false,false),empty.first)
                assertEquals(empty.first,empty.second)
            }
        }
    }
    @Test fun oneEmptyQueueDoesNotPreventOppositeDirectionDelivery()=fixture{sa,sb->
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                repeat(2){round(da,db)}
                HouseholdProfileService(sb).recordPlayback(b,mb,15000,false)
                val result=round(da,db)
                assertEquals(HouseholdDuplexDelivery.Result(false,true),result.first)
                assertEquals(HouseholdDuplexDelivery.Result(true,false),result.second)
                assertEquals(15000L,sa.read().viewing.single().positionMs)
            }
        }
    }
    @Test fun wrongSecretDoesNotPrepareOrConsumeAnyQueueHead()=fixture{sa,sb->
        val beforeA=sa.read();val beforeB=sb.read()
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,ByteArray(32){99},pair,b,a).use{db->
                supervisorScope {
                    ServerSocket(0,1,loop).use{server->
                        server.soTimeout=7000
                        val response=async(Dispatchers.IO){runCatching{db.respond(server.accept())}}
                        val request=runCatching{da.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))}
                        assertTrue(request.isFailure&&response.await().isFailure)
                    }
                }
            }
        }
        assertEquals(beforeA,sa.read());assertEquals(beforeB,sb.read())
        assertEquals(2,sa.pending().size);assertEquals(2,sb.pending().size)
    }
    @Test fun lostPriorAckIsSafelyRetriedInDuplexRound()=fixture{sa,sb->
        HouseholdPeerEnvelope(secret,pair,a,b).use{ea->
            HouseholdPeerEnvelope(secret,pair,b,a).use{eb->
                val prepared=requireNotNull(sa.prepareNext(ea))
                sb.receiveAndAcknowledge(eb,prepared)
                // Deliberately do not acknowledge sender. Exact packet remains durable.
                assertContentEquals(prepared,sa.prepareNext(ea))
            }
        }
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                assertEquals(HouseholdDuplexDelivery.Result(true,true),round(da,db).first)
                assertEquals(1,sa.pending().size)
                assertEquals(1,sb.pending().size)
                round(da,db)
                assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
            }
        }
    }
}
