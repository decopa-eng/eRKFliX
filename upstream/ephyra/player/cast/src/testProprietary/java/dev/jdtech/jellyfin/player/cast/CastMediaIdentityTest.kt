package dev.jdtech.jellyfin.player.cast

import com.google.android.gms.cast.MediaInfo
import dev.jdtech.jellyfin.domain.common.model.toItemId
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34])
class CastMediaIdentityTest {
    private val id = "0b0e4e6f-1c8a-4d1f-9a3b-2c1d0e9f8a7b"

    @Test
    fun `opaque media identities are unique and leave existing custom data intact`() {
        val first =
            JSONObject().put("itemId", id).put("existing", "kept").apply { stampCastMediaToken() }
        val second = JSONObject().put("itemId", id).apply { stampCastMediaToken() }
        assertTrue(requireNotNull(media(first).castMediaToken()).isNotBlank())
        assertNotEquals(media(first).castMediaToken(), media(second).castMediaToken())
        assertEquals("kept", first.getString("existing"))
        assertNull(media(JSONObject().put("itemId", id)).castMediaToken())
    }

    @Test
    fun `queue entry media keeps its own identity without borrowing fresh status token`() {
        val queue = media(JSONObject().put("itemId", id).apply { stampCastMediaToken() })
        val status = media(JSONObject().put("itemId", id).apply { stampCastMediaToken() })
        assertEquals(queue.castMediaToken(), receiverQueueItem(7, queue, status).mediaToken)
        assertEquals(status.castMediaToken(), receiverQueueItem(7, null, status).mediaToken)
        val legacyQueue = media(JSONObject().put("itemId", id))
        assertNull(receiverQueueItem(7, legacyQueue, status).mediaToken)
        val foreignQueue = media(JSONObject().apply { stampCastMediaToken() })
        assertEquals(status.castMediaToken(), receiverQueueItem(7, foreignQueue, status).mediaToken)
        assertEquals(id.toItemId(), receiverQueueItem(7, foreignQueue, status).itemId)
    }

    private fun media(customData: JSONObject): MediaInfo =
        MediaInfo.Builder("https://example.test/video")
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType("video/mp4")
            .setCustomData(customData)
            .build()
}
