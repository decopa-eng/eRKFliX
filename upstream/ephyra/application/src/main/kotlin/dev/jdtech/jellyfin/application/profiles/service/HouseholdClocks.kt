package dev.jdtech.jellyfin.application.profiles.service

/** Injectable wall and monotonic clocks. Production defaults live only in
 * constructor parameters; tests can supply deterministic clock functions. */
class HouseholdClocks(
    val wallMs:()->Long=System::currentTimeMillis,
    val monotonicMs:()->Long={System.nanoTime()/1_000_000},
    val nanoTime:()->Long=System::nanoTime,
)
