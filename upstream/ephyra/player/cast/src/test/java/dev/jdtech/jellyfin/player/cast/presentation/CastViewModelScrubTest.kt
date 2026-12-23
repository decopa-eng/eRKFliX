package dev.jdtech.jellyfin.player.cast.presentation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.settings.port.MediaSegmentSettings
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.ItemTrickplayInfo
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.player.cast.CastPlayerController
import dev.jdtech.jellyfin.player.cast.CastSessionManager
import dev.jdtech.jellyfin.player.cast.models.CastAvailability
import dev.jdtech.jellyfin.player.cast.models.CastConnectionState
import dev.jdtech.jellyfin.player.cast.models.CastError
import dev.jdtech.jellyfin.player.cast.models.CastMediaItem
import dev.jdtech.jellyfin.player.cast.models.CastPlaybackStatus
import dev.jdtech.jellyfin.player.cast.models.CastPlayerState
import dev.jdtech.jellyfin.player.cast.models.Device
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import dev.jdtech.jellyfin.player.core.domain.models.TrickplayInfo
import dev.jdtech.jellyfin.player.local.PlayerDevice
import dev.jdtech.jellyfin.player.local.domain.TrickplaySheetFailures
import dev.jdtech.jellyfin.testing.fakeRole
import dev.jdtech.jellyfin.testing.kotlinName
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CastViewModelScrubTest {
    private val id = "item".toItemId()
    private val phoneSource = "phone".toMediaSourceId()
    private val receiverSource = "receiver".toMediaSourceId()
    private val phoneLayout = TrickplayInfo(16, 9, 2, 1, 2, 10_000, 0)
    private val receiverLayout = ItemTrickplayInfo(12, 9, 2, 1, 2, 10_000, 0)
    private val currentItem = MutableStateFlow<CastMediaItem?>(null)
    private val player = MutableStateFlow(CastPlayerState(status = CastPlaybackStatus.PLAYING))
    private val connection = MutableStateFlow(CastConnectionState.CONNECTED)
    private val seeks = mutableListOf<Long>()
    private var trickplayEnabled = true
    private var catalogLoads = 0
    private var catalogUnavailable = false
    private val requests = Channel<SheetRequest>(Channel.UNLIMITED)
    private lateinit var model: CastViewModel

    private class SheetRequest(
        val itemId: ItemId,
        val sourceId: MediaSourceId?,
        val width: Int,
        val reply: CompletableDeferred<ByteArray> = CompletableDeferred(),
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val sessions =
            fakeRole<CastSessionManager> { _, method, _ ->
                when (method.kotlinName) {
                    "getAvailability" -> CastAvailability.AVAILABLE
                    "getConnectionState" -> connection
                    "getAvailableDevices" -> MutableStateFlow(emptyList<Device>())
                    "getConnectedDevice" -> MutableStateFlow<Device?>(null)
                    "init" -> Unit
                    else -> error("Unexpected session call ${method.kotlinName}")
                }
            }
        val controller =
            fakeRole<CastPlayerController> { _, method, args ->
                when (method.kotlinName) {
                    "getCurrentItem" -> currentItem
                    "getPlayerState" -> player
                    "getErrors" -> emptyFlow<CastError>()
                    "seekTo" -> {
                        seeks += args!!.single() as Long
                    }
                    else -> error("Unexpected player call ${method.kotlinName}")
                }
            }
        val metadata =
            fakeRole<ItemCatalog> { _, method, _ ->
                check(method.kotlinName == "getItem")
                catalogLoads++
                if (catalogUnavailable) throw IOException("The catalog is unavailable")
                movie()
            }
        val otherMedia =
            fakeRole<PlaybackMedia> { _, method, _ ->
                check(method.kotlinName == "getSegments")
                emptyList<Nothing>()
            }
        val media =
            object : PlaybackMedia by otherMedia {
                override suspend fun getTrickplayData(
                    itemId: ItemId,
                    width: Int,
                    index: Int,
                    mediaSourceId: MediaSourceId?,
                ): ByteArray {
                    assertEquals(0, index)
                    val request = SheetRequest(itemId, mediaSourceId, width)
                    requests.send(request)
                    return request.reply.await()
                }
            }
        model =
            CastViewModel(
                sessionManager = sessions,
                playerController = controller,
                catalog = metadata,
                media = media,
                segmentSettings =
                    fakeRole<MediaSegmentSettings> { _, method, _ ->
                        when (method.kotlinName) {
                            "getActions" -> emptyMap<String, String>()
                            "getSkipButtonDurationSeconds",
                            "getNextEpisodeThresholdMs" -> 0L
                            "getAutoSkipMode" -> ""
                            "getOnSeekBar" -> false
                            else -> error("Unexpected segment setting ${method.kotlinName}")
                        }
                    },
                playerSettings = fakeRole<PlayerSettings> { _, _, _ -> trickplayEnabled },
                device = fakeRole<PlayerDevice> { _, _, _ -> null },
            )
    }

    @AfterEach
    fun tearDown() {
        currentItem.value = null
        Dispatchers.resetMain()
    }

    @Test
    fun `the latest tile wins a slow sheet and release seeks exactly once`() = runBlocking {
        val target = play(source = phoneSource)
        model.scrubTo(target, 1_000L)
        val request = nextRequest()
        model.scrubTo(target, 16_000L)
        assertTrue(seeks.isEmpty())
        request.reply.complete(sheet(request.width))

        val bitmap = nextPreview()
        assertEquals(16, bitmap.width)
        assertTrue(Color.blue(bitmap.getPixel(8, 4)) > Color.red(bitmap.getPixel(8, 4)))
        assertTrue(requests.tryReceive().isFailure)

        model.finishScrub(target)
        model.finishScrub(target)
        assertEquals(listOf(16_000L), seeks)
        assertNull(model.state.value.scrubPreview)
        assertNull(model.state.value.scrubPositionMs)
    }

    @Test
    fun `a shorter duration clamps the scrub and refreshes the tile without seeking`() =
        runBlocking {
            val target = play(source = phoneSource)
            model.scrubTo(target, 16_000L)
            val request = nextRequest()
            request.reply.complete(sheet(request.width))
            val secondTile = nextPreview()
            assertEquals(Color.BLUE, secondTile.getPixel(8, 4))

            player.update { it.copy(duration = 12_000L) }
            assertEquals(12_000L, model.state.value.scrubPositionMs)
            assertSame(secondTile, model.state.value.scrubPreview)

            player.update { it.copy(duration = 5_000L) }
            assertEquals(target, model.state.value.seekTarget)
            assertEquals(5_000L, model.state.value.scrubPositionMs)
            val firstTile = nextPreview()
            assertEquals(Color.RED, firstTile.getPixel(8, 4))
            assertTrue(requests.tryReceive().isFailure)
            assertTrue(seeks.isEmpty())

            model.finishScrub(target)
            assertEquals(listOf(5_000L), seeks)
        }

    @Test
    fun `a source change clears the old drag and requests the actual receiver layout`() =
        runBlocking {
            val oldTarget = play(source = phoneSource)
            model.scrubTo(oldTarget, 5_000L)
            val old = nextRequest()
            val newTarget = play(source = receiverSource)
            assertNull(model.state.value.scrubPositionMs)
            assertNull(model.state.value.scrubPreview)

            model.scrubTo(newTarget, 10_000L)
            model.finishScrub(oldTarget)
            assertTrue(seeks.isEmpty())
            val new = nextRequest()
            assertEquals(id, new.itemId)
            assertEquals(receiverSource, new.sourceId)
            assertEquals(receiverLayout.width, new.width)
            old.reply.complete(sheet(old.width))
            new.reply.complete(sheet(new.width))

            val bitmap = nextPreview()
            assertEquals(receiverLayout.width, bitmap.width)
            assertEquals(receiverLayout.height, bitmap.height)
            model.finishScrub(newTarget)
            assertEquals(listOf(10_000L), seeks)
        }

    @Test
    fun `an unrecognized receiver version never substitutes the phone thumbnails`() {
        val target = play(source = "no-previews".toMediaSourceId())
        model.scrubTo(target, 5_000L)
        assertNull(model.state.value.scrubPreview)
        assertTrue(requests.tryReceive().isFailure)
        model.finishScrub(target)
        assertEquals(listOf(5_000L), seeks)

        ShadowSystemClock.advanceBy(Duration.ofMillis(TrickplaySheetFailures.RETRY_AFTER_MS))
        model.scrubTo(target, 7_000L)
        assertEquals(1, catalogLoads)
        assertNull(model.state.value.scrubPreview)
    }

    @Test
    fun `a failed catalog request can retry after the trickplay backoff`() = runBlocking {
        catalogUnavailable = true
        val target = play(source = receiverSource)
        model.scrubTo(target, 2_000L)
        assertEquals(1, catalogLoads)
        model.cancelScrub(target)

        catalogUnavailable = false
        ShadowSystemClock.advanceBy(Duration.ofMillis(TrickplaySheetFailures.RETRY_AFTER_MS - 1))
        model.scrubTo(target, 4_000L)
        assertEquals(1, catalogLoads)
        assertNull(model.state.value.scrubPreview)

        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        model.scrubTo(target, 6_000L)
        val request = nextRequest()
        assertEquals(2, catalogLoads)
        assertEquals(receiverSource, request.sourceId)
        request.reply.complete(sheet(request.width))
        assertEquals(receiverLayout.width, nextPreview().width)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun `cancel and receiver reload discard a drag and unknown duration disables scrubbing`() {
        trickplayEnabled = false
        val target = play(source = phoneSource)
        model.scrubTo(target, 8_000L)
        model.cancelScrub(target)
        model.finishScrub(target)
        assertTrue(seeks.isEmpty())
        assertNull(model.state.value.scrubPositionMs)

        model.scrubTo(target, 9_000L)
        player.update { it.copy(load = it.load + 1, positionItemId = null, duration = 0L) }
        model.finishScrub(target)
        assertTrue(seeks.isEmpty())
        assertNull(model.state.value.seekTarget)

        player.update { it.copy(positionItemId = id, duration = 1L) }
        val tiny = assertNotNull(model.state.value.seekTarget)
        model.scrubTo(tiny, 900L)
        model.finishScrub(tiny)
        assertEquals(listOf(1L), seeks)
        assertTrue(requests.tryReceive().isFailure)
    }

    private fun play(source: MediaSourceId): CastSeekTarget {
        currentItem.value =
            CastMediaItem(
                item = PlayerItem("Movie", id, phoneSource, 0L, trickplayInfo = phoneLayout),
                source = ItemSource(source, "", ItemSourceType.REMOTE, "", 0L, emptyList()),
            )
        player.update { it.copy(positionItemId = id, duration = 20_000L) }
        return assertNotNull(model.state.value.seekTarget)
    }

    private suspend fun nextRequest(): SheetRequest = withTimeout(5_000L) { requests.receive() }

    private suspend fun nextPreview(): Bitmap =
        withTimeout(5_000L) { model.state.mapNotNull { it.scrubPreview }.first() }

    private fun sheet(width: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width * 2, 9, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        Canvas(bitmap)
            .drawRect(width.toFloat(), 0f, width * 2f, 9f, Paint().apply { color = Color.BLUE })
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }

    private fun movie() =
        Movie(
            id = id,
            name = "Movie",
            originalTitle = null,
            overview = "",
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            runtimeTicks = 200_000_000L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            people = emptyList(),
            genres = emptyList(),
            communityRating = null,
            officialRating = null,
            status = "",
            productionYear = null,
            endDate = null,
            trailer = null,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = mapOf(receiverSource to receiverLayout),
        )
}
