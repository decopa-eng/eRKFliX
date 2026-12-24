package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.json.Json

/** Only the typed single-field/record update, not a profile backup or credential. */
object HouseholdPeerUpdateCodec {
    const val MAX_BYTES = 8192
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }

    fun encode(update: HouseholdPeerUpdate): ByteArray =
        json.encodeToString(HouseholdPeerUpdate.serializer(), update).encodeToByteArray()
            .also { require(it.size in 1..MAX_BYTES) }

    fun decode(bytes: ByteArray): HouseholdPeerUpdate {
        require(bytes.size in 1..MAX_BYTES)
        return json.decodeFromString(HouseholdPeerUpdate.serializer(),bytes.decodeToString(throwOnInvalidSequence = true))
    }
}

/** Journal representation stays in the serializable domain layer. */
object HouseholdPeerStateCodec {
    private const val MAX_BYTES=16*1024*1024-29
    private val json=Json { ignoreUnknownKeys=false; isLenient=false }
    fun encode(state: HouseholdPeerState): ByteArray =
        json.encodeToString(HouseholdPeerState.serializer(),state).encodeToByteArray()
            .also {require(it.size in 1..MAX_BYTES)}
    fun decode(data: ByteArray): HouseholdPeerState {
        require(data.size in 1..MAX_BYTES)
        return json.decodeFromString(HouseholdPeerState.serializer(),data.decodeToString(throwOnInvalidSequence=true))
    }
}
