package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.domain.server.model.ServerException
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

/** #771: what the fake does beyond the contract, as the Jellyfin client does it. */
class FakeMediaServerTest {
    private val library = ContractLibrary

    @Test
    fun `a failing server still builds URLs and switches server`() {
        val server = FakeMediaServer().apply { failWith(ServerException.HttpStatus(500)) }

        assertNotNull(server.playback.chapterImageUrl(library.movieWithResume.id, 0, "tag"))
        assertNotNull(server.playback.seasonBackdropUrl(library.season1.id))
        server.session.use("http://other.server", "other", library.userId)
        assertEquals("http://other.server", server.session.baseUrl)
    }

    @Test
    fun `a 401 reports the session's token as refused`() = runTest {
        val server = FakeMediaServer().apply { failWith(ServerException.HttpStatus(401)) }
        val refused = async { server.session.unauthorized.first() }
        yield()

        runCatching { server.items.item(library.movieWithResume.id) }

        assertEquals(FakeMediaServer.TOKEN, refused.await())
    }

    @Test
    fun `quick connect signs in as the user who approved it, not the first one`() = runTest {
        val twoUsers =
            object : FakeLibrary by library {
                override val users = mapOf("alice" to "a", "bob" to "b")
            }
        val connector = FakeServerConnector(twoUsers)
        val bob = connector.login(library.address, "bob", "b")
        val request = connector.startQuickConnect(library.address)

        connector.authorizeQuickConnect(library.address, bob.accessToken, request.code)

        assertEquals("bob", connector.loginWithQuickConnect(library.address, request.secret).name)
    }
}
