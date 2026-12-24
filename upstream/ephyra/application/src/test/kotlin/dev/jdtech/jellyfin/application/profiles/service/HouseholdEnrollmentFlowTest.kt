package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdSyncKey
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdEnrollmentFlowTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pair="00000000-0000-0000-0000-000000000005"
    private val scope=setOf(HouseholdSyncKey(p,m))
    private val secret=ByteArray(32){it.toByte()}
    private var wall=1000L
    private var mono=5000L
    private fun issuer()=HouseholdEnrollmentFlow.issuer(secret,pair,a,b,scope,61000,{wall},{mono})
    private fun joiner()=HouseholdEnrollmentFlow.joiner(secret,pair,b,a,scope,61000,{wall},{mono})

    @Test fun orderedMutualSessionRequiresFinalProofAndConsumesBoth() {
        issuer().use{i->joiner().use{j->
            assertFailsWith<IllegalStateException>{i.confirm(HouseholdEnrollmentFlow.Confirmation(ByteArray(32)),true)}
            val response=j.respond(i.challenge(),true)
            assertFailsWith<IllegalStateException>{j.respond(i.challenge(),true)}
            val finish=i.accept(response,true)
            j.finish(finish,true).use{result->
                assertFailsWith<IllegalArgumentException>{i.confirm(HouseholdEnrollmentFlow.Confirmation(ByteArray(32)),true)}
                val key=i.confirm(result.confirmation,true)
                try{assertContentEquals(result.wire,key);assertFalse(key.contentEquals(secret))}
                finally{key.fill(0)}
                assertFailsWith<IllegalStateException>{i.confirm(result.confirmation,true)}
                assertFailsWith<IllegalStateException>{j.finish(finish,true)}
            }
        }}
    }
    @Test fun replayedResponseCannotEnrollFreshIssuerSession() {
        issuer().use{old->joiner().use{j->
            val response=j.respond(old.challenge(),true)
            issuer().use{fresh->
                assertFailsWith<IllegalArgumentException>{fresh.accept(response,true)}
            }
            old.accept(response,true)
        }}
    }
    @Test fun tamperedIssuerChallengeOrProofReject() {
        issuer().use{i->joiner().use{j->
            val altered=i.challenge().apply{this[0]=(this[0].toInt() xor 1).toByte()}
            val response=j.respond(altered,true)
            assertFailsWith<IllegalArgumentException>{i.accept(response,true)}
        }}
        issuer().use{i->joiner().use{j->
            val finish=i.accept(j.respond(i.challenge(),true),true)
            finish.proof[0]=(finish.proof[0].toInt() xor 1).toByte()
            assertFailsWith<IllegalArgumentException>{j.finish(finish,true)}
        }}
    }
    @Test fun rollbackOfWallClockCannotExtendSession() {
        issuer().use{i->joiner().use{j->
            val response=j.respond(i.challenge(),true)
            wall=500;mono+=60000
            assertFailsWith<IllegalArgumentException>{i.accept(response,true)}
        }}
    }
    @Test fun explicitApprovalAtEachTransition() {
        issuer().use{i->joiner().use{j->
            assertFailsWith<IllegalArgumentException>{j.respond(i.challenge(),false)}
            val response=j.respond(i.challenge(),true)
            assertFailsWith<IllegalArgumentException>{i.accept(response,false)}
            val finish=i.accept(response,true)
            assertFailsWith<IllegalArgumentException>{j.finish(finish,false)}
            j.finish(finish,true).use{result->
                assertFailsWith<IllegalArgumentException>{i.confirm(result.confirmation,false)}
                i.confirm(result.confirmation,true).fill(0)
            }
        }}
    }
}
