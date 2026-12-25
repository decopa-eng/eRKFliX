package dev.jdtech.jellyfin.player.local.archive

import android.os.ParcelFileDescriptor

/** Fixture-only entry; exact production adapter is copied at CI runtime. */
object FixtureAccess {
    fun flags(fd: ParcelFileDescriptor): Int = ArchiveDescriptorFlags.get(fd)
}
