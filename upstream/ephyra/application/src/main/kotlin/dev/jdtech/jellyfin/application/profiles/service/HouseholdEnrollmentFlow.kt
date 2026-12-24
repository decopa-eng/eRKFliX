package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdSyncKey
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Role-bound wrapper for the accepted enrollment transcript. Both random challenges
 * are bound to the proof; a new issuer session cannot accept an old response.
 * No public listener, QR acquisition or durable activation here.
 */
object HouseholdEnrollmentFlow {
    private fun combine(issuer: ByteArray,joiner: ByteArray):ByteArray {
        require(issuer.size==32 && joiner.size==32)
        return MessageDigest.getInstance("SHA-256")
            .digest("eRKVision/enrollment-challenges/v1".encodeToByteArray()+issuer+joiner)
    }
    private fun receipt(wire:ByteArray,combined:ByteArray):ByteArray {
        val mac=Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(wire,"HmacSHA256"))
        return mac.doFinal("eRKVision/enrollment-final/v1".encodeToByteArray()+combined)
    }
    /** Time budget is fixed when constructed; backward wall clock movement
     * cannot extend it. A new process/session still needs a durable invite ledger. */
    private class Lifetime(expiry:Long,wall:()->Long,private val mono:()->Long) {
        private val started=mono()
        private val initial=wall()
        private val budget=expiry-initial
        init {require(initial in 0..Long.MAX_VALUE-300_000 && budget in 1..300_000)}
        fun check() {
            val elapsed=mono()-started
            require(elapsed>=0 && elapsed<budget){"Enrollment session expired"}
        }
    }
    class Response internal constructor(internal val challenge:ByteArray,internal val proof:ByteArray)
    class Finish internal constructor(internal val proof:ByteArray)
    class Confirmation internal constructor(internal val receipt:ByteArray)
    class Issuer internal constructor(private val transcript:HouseholdEnrollment,
        private val checkTime:()->Unit):AutoCloseable {
        private val challenge=HouseholdEnrollment.newChallenge()
        private var combined:ByteArray?=null
        private var accepted:HouseholdEnrollment.Accepted?=null
        private var closed=false
        @Synchronized fun challenge():ByteArray {
            check(!closed && accepted==null);checkTime()
            return challenge.copyOf()
        }
        @Synchronized fun accept(response:Response,approved:Boolean):Finish {
            check(!closed && accepted==null);checkTime();require(approved)
            val bound=combine(challenge,response.challenge)
            val result=transcript.acceptJoin(bound,response.proof,true)
            combined=bound;accepted=result
            return Finish(result.issuerProof.copyOf())
        }
        /** Only after a correct final proof does issuer expose wire key to
         * the caller's future durable enrollment transaction. */
        @Synchronized fun confirm(confirmation:Confirmation,approved:Boolean):ByteArray {
            check(!closed);checkTime();require(approved)
            val result=checkNotNull(accepted)
            require(MessageDigest.isEqual(receipt(result.wire,checkNotNull(combined)),confirmation.receipt))
            val key=result.wire.copyOf()
            close()
            return key
        }
        @Synchronized override fun close() {
            closed=true;accepted?.close();accepted=null;challenge.fill(0);combined?.fill(0);transcript.close()
        }
    }
    class Joiner internal constructor(private val transcript:HouseholdEnrollment,
        private val checkTime:()->Unit):AutoCloseable {
        private var combined:ByteArray?=null
        private var closed=false
        @Synchronized fun respond(issuerChallenge:ByteArray,approved:Boolean):Response {
            check(!closed && combined==null);checkTime();require(approved)
            val challenge=HouseholdEnrollment.newChallenge()
            val bound=combine(issuerChallenge,challenge)
            val proof=transcript.joinProof(bound,true)
            combined=bound
            return Response(challenge,proof)
        }
        @Synchronized fun finish(finish:Finish,approved:Boolean):JoinerResult {
            check(!closed);checkTime();require(approved)
            val bound=checkNotNull(combined)
            val key=transcript.finishJoin(bound,finish.proof,true)
            val result=JoinerResult(key,Confirmation(receipt(key,bound)))
            close()
            return result
        }
        @Synchronized override fun close() {
            closed=true;combined?.fill(0);transcript.close()
        }
    }
    class JoinerResult internal constructor(val wire:ByteArray,val confirmation:Confirmation):AutoCloseable {
        override fun close(){wire.fill(0);confirmation.receipt.fill(0)}
    }

    fun issuer(secret:ByteArray,pairing:String,local:String,remote:String,scope:Set<HouseholdSyncKey>,
        expiry:Long,wall:()->Long=System::currentTimeMillis,monotonicMs:()->Long={System.nanoTime()/1_000_000}):Issuer {
        val time=Lifetime(expiry,wall,monotonicMs)
        return Issuer(HouseholdEnrollment.session(secret,pairing,local,remote,scope,expiry,wall),time::check)
    }
    fun joiner(secret:ByteArray,pairing:String,local:String,remote:String,scope:Set<HouseholdSyncKey>,
        expiry:Long,wall:()->Long=System::currentTimeMillis,monotonicMs:()->Long={System.nanoTime()/1_000_000}):Joiner {
        val time=Lifetime(expiry,wall,monotonicMs)
        return Joiner(HouseholdEnrollment.session(secret,pairing,remote,local,scope,expiry,wall),time::check)
    }
}
