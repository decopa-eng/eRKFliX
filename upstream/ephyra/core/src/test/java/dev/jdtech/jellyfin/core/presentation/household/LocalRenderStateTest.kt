package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRenderStateTest {
    @Test fun firstFrameEnablesRecordOnlyAfterRender() {
        val waiting = LocalRenderState.AWAITING
        assertFalse(waiting.canRecord)
        assertNull(waiting.failure)
        val rendered = waiting.firstFrame()
        assertTrue(rendered.canRecord)
        assertNull(rendered.failure)
        assertSame(rendered, rendered.firstFrame())
    }

    @Test fun timeoutCannotBeReversedByLateFrame() {
        val failed = LocalRenderState.AWAITING.fail(LocalRenderFailure.FIRST_FRAME_TIMEOUT)
        assertFalse(failed.canRecord)
        assertSame(failed, failed.firstFrame())
        assertEquals(LocalRenderFailure.FIRST_FRAME_TIMEOUT, failed.failure)
    }

    @Test fun playerErrorBeforeOrAfterFirstFrameDisablesRecording() {
        for (start in listOf(LocalRenderState.AWAITING, LocalRenderState.AWAITING.firstFrame())) {
            val failed = start.fail(LocalRenderFailure.PLAYER_ERROR)
            assertFalse(failed.canRecord)
            assertSame(failed, failed.firstFrame())
            assertEquals(LocalRenderFailure.PLAYER_ERROR, failed.failure)
        }
    }

    @Test fun firstFailureReasonIsPreservedAcrossRepeatedEvents() {
        val failed = LocalRenderState.AWAITING.fail(LocalRenderFailure.SETUP_ERROR)
        for (reason in LocalRenderFailure.entries) assertSame(failed, failed.fail(reason))
        assertSame(failed, failed.firstFrame())
        assertFalse(failed.canRecord)
    }

    @Test fun newSelectionStartsWithIndependentAwaitingState() {
        val old = LocalRenderState.AWAITING.firstFrame().fail(LocalRenderFailure.PLAYER_ERROR)
        val next = LocalRenderState.AWAITING
        assertNull(next.failure)
        assertTrue(next.firstFrame().canRecord)
        assertFalse(old.canRecord)
    }
}
