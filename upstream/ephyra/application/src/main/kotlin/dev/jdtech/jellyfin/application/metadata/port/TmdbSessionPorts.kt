package dev.jdtech.jellyfin.application.metadata.port

/** No Android dependencies; implemented at the application composition root. */
interface TmdbCredentialStore {
    suspend fun read(): String?
    suspend fun provision(token: String)
    suspend fun revoke()
}

interface TmdbSessionResources {
    /** Invalidate metadata cache generation even for same-token replacement. */
    fun invalidateMetadata()
    fun enableArtwork()
    suspend fun disableArtwork()
}
