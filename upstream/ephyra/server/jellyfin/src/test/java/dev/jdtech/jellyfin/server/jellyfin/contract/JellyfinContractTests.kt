package dev.jdtech.jellyfin.server.jellyfin.contract

import android.app.Application
import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.domain.server.port.MediaServer
import dev.jdtech.jellyfin.domain.server.port.ServerConnector
import dev.jdtech.jellyfin.repository.StandInServer
import dev.jdtech.jellyfin.server.jellyfin.JellyfinDeviceProfiles
import dev.jdtech.jellyfin.server.jellyfin.JellyfinMediaServer
import dev.jdtech.jellyfin.server.jellyfin.JellyfinServerConnector
import dev.jdtech.jellyfin.server.jellyfin.toUuid
import dev.jdtech.jellyfin.testing.ContractLibrary
import dev.jdtech.jellyfin.testing.ContractLibrary.Part
import dev.jdtech.jellyfin.testing.ItemContract
import dev.jdtech.jellyfin.testing.ItemExtrasContract
import dev.jdtech.jellyfin.testing.ItemListContract
import dev.jdtech.jellyfin.testing.PlaybackContract
import dev.jdtech.jellyfin.testing.ServerConnectorContract
import dev.jdtech.jellyfin.testing.ServerInfoContract
import dev.jdtech.jellyfin.testing.UserDataContract
import java.io.Closeable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.extension.RegisterExtension
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

// #771: the Jellyfin adapter passes the contract suites of `testing`, against the recordings of
// the Docker test server, or against that server itself with EPHYRA_TEST_SERVER (see
// ContractServer). FakeMediaServerContractTest in `testing` runs the same suites on the fake.

/** The adapter's ports over [baseUrl], signed in as the library's user with the token `token`. */
private fun jellyfinAt(baseUrl: String): MediaServer {
    val context = StandInServer.context()
    val api =
        JellyfinApi(context).apply {
            api.update(baseUrl = baseUrl, accessToken = LiveServer.FAKE_TOKEN)
            userId = ContractLibrary.userId.toUuid()
        }
    return JellyfinMediaServer(api, JellyfinDeviceProfiles())
}

/**
 * The servers that fail, for the suites' failure tests: no recordings, a stand-in of their own.
 * Closed after each test.
 */
private class FailingServers : Closeable {
    /** Answers every request with HTTP 500. */
    val failing = StandInServer(concurrent = true) { StandInServer.Response(500) }

    /** Takes every request and answers none in time. */
    val stalling =
        StandInServer(concurrent = true) {
            Thread.sleep(60_000)
            StandInServer.Response(500)
        }

    /** A port where nothing listens any more. */
    val unreachable: String = StandInServer().use { it.baseUrl }

    override fun close() {
        failing.close()
        stalling.close()
    }
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinItemContractTest : ItemContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override val notOnServer: Set<Part>
        get() = contract.notOnServer

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinItemListContractTest : ItemListContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override val notOnServer: Set<Part>
        get() = contract.notOnServer

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinItemExtrasContractTest : ItemExtrasContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override val notOnServer: Set<Part>
        get() = contract.notOnServer

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinServerInfoContractTest : ServerInfoContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override val notOnServer: Set<Part>
        get() = contract.notOnServer

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinUserDataContractTest : UserDataContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinPlaybackContractTest : PlaybackContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override val notOnServer: Set<Part>
        get() = contract.notOnServer

    override fun server(): MediaServer = jellyfinAt(contract.baseUrl)

    override fun failingServer(): MediaServer = jellyfinAt(servers.failing.baseUrl)

    override fun unreachableServer(): MediaServer = jellyfinAt(servers.unreachable)

    override fun stallingServer(): MediaServer = jellyfinAt(servers.stalling.baseUrl)

    @AfterEach fun stop() = servers.close()
}

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinServerConnectorContractTest : ServerConnectorContract() {
    @JvmField @RegisterExtension val contract = ContractServer()
    private val servers = FailingServers()

    override fun connector(): ServerConnector =
        JellyfinServerConnector(JellyfinApi(StandInServer.context()))

    override val address: String
        get() = contract.baseUrl

    override val failingAddress: String
        get() = servers.failing.baseUrl

    override val unreachableAddress: String
        get() = servers.unreachable

    @AfterEach fun stop() = servers.close()
}

/** Live-only two-version check: never accept recorded stand-in responses for this gate. */
@org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
    named = "EPHYRA_TEST_SERVER",
    matches = "http://127[.]0[.]0[.]1:8096",
)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinLiveSourceVersionTest {
    @JvmField @RegisterExtension val contract = ContractServer()

    @org.junit.jupiter.api.Test
    fun actualServerPreservesTwoExplicitSourceIdentities() = kotlinx.coroutines.test.runTest {
        check(LiveServer.instance != null)
        val playback = jellyfinAt(contract.baseUrl).playback
        val id = ContractLibrary.movieWithTwoVersions.id
        val target = dev.jdtech.jellyfin.domain.playback.model.PlaybackTarget.LocalPlayer(
            dev.jdtech.jellyfin.domain.playback.model.PlayerEngineId.MPV, directPlayDolbyVision = false)
        val request = dev.jdtech.jellyfin.domain.playback.port.PlaybackRequest(id, target, includePath = true)
        val sources = playback.sources(request)
        kotlin.test.assertEquals(2, sources.size)
        kotlin.test.assertEquals(2, sources.map { it.id }.distinct().size)
        val dimensions = sources.associate { source ->
            source.id to kotlin.test.assertNotNull(
                dev.jdtech.jellyfin.domain.catalog.rule.reportedSourceVideoDimensions(source))
        }
        kotlin.test.assertEquals(setOf(640 to 360, 1280 to 720),
            dimensions.values.map { it.width to it.height }.toSet())
        for (source in sources) {
            val selected = playback.sources(request.copy(mediaSourceId = source.id))
                .single { it.id == source.id }
            kotlin.test.assertEquals(dimensions[source.id],
                dev.jdtech.jellyfin.domain.catalog.rule.reportedSourceVideoDimensions(selected))
            kotlin.test.assertFalse(selected.transcoded)
            kotlin.test.assertTrue(selected.path.isNotBlank())
            val capped = playback.sources(request.copy(mediaSourceId = source.id, maxBitrate = 100_000))
                .single { it.id == source.id }
            kotlin.test.assertTrue(capped.path.isNotBlank())
        }
    }
}
