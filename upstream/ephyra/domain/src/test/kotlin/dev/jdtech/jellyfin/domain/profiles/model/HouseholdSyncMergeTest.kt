package dev.jdtech.jellyfin.domain.profiles.model

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class HouseholdSyncMergeTest {
    private val a = "00000000-0000-0000-0000-000000000001"
    private val b = "00000000-0000-0000-0000-000000000002"
    private val p = "00000000-0000-0000-0000-000000000003"
    private val m = "00000000-0000-0000-0000-000000000004"
    private val key = HouseholdSyncKey(p, m)
    private fun rev(n: Long, device: String = a) = HouseholdRevision(n, device)
    private fun progress(n: Long, pos: Long, watched: Boolean = false, device: String = a) =
        HouseholdVersioned(rev(n, device), HouseholdProgress(pos, watched))
    private fun favorite(n: Long, value: Boolean, device: String = a) =
        HouseholdVersioned(rev(n, device), value)

    @Test
    fun concurrentDifferentFieldsArePreserved() {
        val left = HouseholdViewingPatch(key, progress(7, 10_000), favorite(4, true))
        val right = HouseholdViewingPatch(key, progress(5, 1000, device = b), favorite(8, false, b))
        val merged = HouseholdSyncMerge.viewing(left, right)
        assertEquals(left.progress, merged.progress)
        assertEquals(right.favorite, merged.favorite)
        assertEquals(merged, HouseholdSyncMerge.viewing(right, left))
    }

    @Test
    fun explicitRewatchResetWinsOverOlderProgress() {
        val left = HouseholdViewingPatch(key, progress(3, 5000, true))
        val reset = HouseholdViewingPatch(key, progress(4, 0, false, b))
        assertEquals(reset, HouseholdSyncMerge.viewing(left, reset))
    }

    @Test
    fun tiesAreDeterministicAndReplayIsIdempotent() {
        val left = HouseholdViewingPatch(key, favorite = favorite(5, true, a))
        val right = HouseholdViewingPatch(key, favorite = favorite(5, false, b))
        assertEquals(right, HouseholdSyncMerge.viewing(left, right))
        assertEquals(right, HouseholdSyncMerge.viewing(right, left))
        assertEquals(right, HouseholdSyncMerge.viewing(right, right))
    }

    @Test
    fun equalRevisionDifferentValueIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            HouseholdSyncMerge.viewing(
                HouseholdViewingPatch(key, favorite = favorite(5, true)),
                HouseholdViewingPatch(key, favorite = favorite(5, false)),
            )
        }
    }

    @Test
    fun unknownProfileMediaAndDeviceAreRejected() {
        val patch = HouseholdViewingPatch(key, favorite = favorite(1, true))
        assertFailsWith<IllegalArgumentException> { HouseholdSyncMerge.validateViewingScope(patch, emptySet(), setOf(a,b)) }
        assertFailsWith<IllegalArgumentException> { HouseholdSyncMerge.validateViewingScope(patch, setOf(key), setOf(b,p)) }
        assertFailsWith<IllegalArgumentException> { HouseholdSyncMerge.viewing(patch, patch.copy(key = HouseholdSyncKey(b,m))) }
        HouseholdSyncMerge.validateViewingScope(patch, setOf(key), setOf(a,b))
    }

    @Test
    fun portablePresentationUsesIndependentRevision() {
        val left = HouseholdPresentationPatch(p, HouseholdVersioned(rev(3), HouseholdPresentation()))
        val right = HouseholdPresentationPatch(p, HouseholdVersioned(rev(4,b), HouseholdPresentation(aspect = HouseholdAspect.ZOOM)))
        assertEquals(right, HouseholdSyncMerge.presentation(left,right))
        assertFailsWith<IllegalArgumentException> { HouseholdSyncMerge.presentation(left,right.copy(profileId = m)) }
    }

    @Test
    fun boundedLogicalClockAndIdentifiers() {
        assertEquals(rev(10), HouseholdRevision.next(a,9))
        assertFailsWith<IllegalArgumentException> { HouseholdRevision.next(a,Long.MAX_VALUE - 1) }
        assertFailsWith<IllegalArgumentException> { HouseholdRevision(0,a) }
        assertFailsWith<IllegalArgumentException> { HouseholdSyncKey(p,"content://local/file") }
        assertFailsWith<IllegalArgumentException> { HouseholdProgress(-1,false) }
        assertFailsWith<IllegalArgumentException> { HouseholdViewingPatch(key) }
    }

    @Test
    fun mergeOrderDoesNotChangeValidResult() {
        val x = HouseholdViewingPatch(key, progress(1,100), favorite(2,true))
        val y = HouseholdViewingPatch(key, progress(3,200,device=b))
        val z = HouseholdViewingPatch(key, favorite = favorite(4,false,b))
        assertEquals(HouseholdSyncMerge.viewing(HouseholdSyncMerge.viewing(x,y),z),
            HouseholdSyncMerge.viewing(x,HouseholdSyncMerge.viewing(z,y)))
    }
}
