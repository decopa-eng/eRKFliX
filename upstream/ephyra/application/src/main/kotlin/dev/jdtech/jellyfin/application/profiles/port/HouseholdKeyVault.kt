package dev.jdtech.jellyfin.application.profiles.port

/** Platform wrapping-key adapter. Callers own and clear returned key bytes.
 * No network or implicit key recreation. */
interface HouseholdKeyVault {
    fun create(pairing:String,local:String,peer:String,wire:ByteArray)
    fun openWire(pairing:String,local:String,peer:String):ByteArray
    fun openDisk(pairing:String,local:String,peer:String):ByteArray
    fun destroyRevoked(pairing:String)
}
