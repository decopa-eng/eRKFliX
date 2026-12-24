package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdSyncKey
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdEnrollmentTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pair="00000000-0000-0000-0000-000000000005"
    private val scope=setOf(HouseholdSyncKey(p,m))
    private val secret=ByteArray(32){it.toByte()}
    private var now=1000L
    private fun session(key:ByteArray=secret,issuer:String=a,joiner:String=b,allowed:Set<HouseholdSyncKey> = scope,expires:Long=61000L)=
        HouseholdEnrollment.session(key,pair,issuer,joiner,allowed,expires){now}
    @Test fun mutualProofDerivesSameSeparateWireKeyAndConsumesBothSessions() {
        session().use{issuer->
            session().use{joiner->
                val challenge=HouseholdEnrollment.newChallenge()
                val proof=joiner.joinProof(challenge,true)
                issuer.acceptJoin(challenge,proof,true).use{accepted->
                    val wire=joiner.finishJoin(challenge,accepted.issuerProof,true)
                    try {
                        assertContentEquals(accepted.wire,wire)
                        assertFalse(wire.contentEquals(secret))
                        assertFailsWith<IllegalStateException>{issuer.acceptJoin(challenge,proof,true)}
                        assertFailsWith<IllegalStateException>{joiner.finishJoin(challenge,accepted.issuerProof,true)}
                    }finally{wire.fill(0)}
                }
            }
        }
    }
    @Test fun wrongSecretScopeDirectionAndChallengeReject() {
        session().use{issuer->
            val challenge=HouseholdEnrollment.newChallenge()
            val bad= listOf(session(ByteArray(32){99}),session(issuer=b,joiner=a),
                session(allowed=setOf(HouseholdSyncKey(p,pair))))
            for(other in bad)other.use{
                assertFailsWith<IllegalArgumentException>{issuer.acceptJoin(challenge,it.joinProof(challenge,true),true)}
            }
            session().use{joiner->
                val proof=joiner.joinProof(challenge,true)
                assertFailsWith<IllegalArgumentException>{issuer.acceptJoin(ByteArray(32),proof,true)}
                assertFailsWith<IllegalArgumentException>{joiner.finishJoin(challenge,proof,true)}
            }
        }
    }
    @Test fun explicitConsentRequiredAtBothEnds() {
        session().use{issuer->
            session().use{joiner->
                val c=HouseholdEnrollment.newChallenge()
                assertFailsWith<IllegalArgumentException>{joiner.joinProof(c,false)}
                val proof=joiner.joinProof(c,true)
                assertFailsWith<IllegalArgumentException>{issuer.acceptJoin(c,proof,false)}
                issuer.acceptJoin(c,proof,true).use{
                    assertFailsWith<IllegalArgumentException>{joiner.finishJoin(c,it.issuerProof,false)}
                }
            }
        }
    }
    @Test fun expirationCloseAndInvalidSecretReject() {
        assertFailsWith<IllegalArgumentException>{session(ByteArray(6))}
        assertFailsWith<IllegalArgumentException>{session(expires=400000)}
        session().use{issuer->
            now=61000
            assertFailsWith<IllegalArgumentException>{issuer.joinProof(ByteArray(32),true)}
        }
        now=1000
        val closed=session()
        closed.close()
        assertFailsWith<IllegalStateException>{closed.joinProof(ByteArray(32),true)}
    }
    @Test fun scopeOrderCanonicalAndDifferentChallengeChangesKey() {
        val extended=scope+HouseholdSyncKey(p,pair)
        fun derive(c:ByteArray):ByteArray {
            session(allowed=extended).use{issuer->
                session(allowed=extended.reversed().toSet()).use{joiner->
                    issuer.acceptJoin(c,joiner.joinProof(c,true),true).use{
                        return joiner.finishJoin(c,it.issuerProof,true)
                    }
                }
            }
        }
        val one=derive(ByteArray(32){1})
        val two=derive(ByteArray(32){2})
        try{assertFalse(one.contentEquals(two))}finally{one.fill(0);two.fill(0)}
    }
}
