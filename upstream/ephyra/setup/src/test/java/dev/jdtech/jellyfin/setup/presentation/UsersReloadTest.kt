package dev.jdtech.jellyfin.setup.presentation

import dev.jdtech.jellyfin.application.profiles.port.UserLocks
import dev.jdtech.jellyfin.application.profiles.service.ProfileLock
import dev.jdtech.jellyfin.application.server.port.StoredUsers
import dev.jdtech.jellyfin.domain.common.model.ServerId
import dev.jdtech.jellyfin.domain.common.model.UserId
import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.common.model.toUserId
import dev.jdtech.jellyfin.domain.server.model.Server
import dev.jdtech.jellyfin.domain.server.model.ServerCapabilities
import dev.jdtech.jellyfin.domain.server.model.User
import dev.jdtech.jellyfin.setup.domain.SetupRepository
import dev.jdtech.jellyfin.setup.presentation.users.UsersViewModel
import dev.jdtech.jellyfin.testing.FakeRoles
import dev.jdtech.jellyfin.testing.fakeProxy
import dev.jdtech.jellyfin.testing.kotlinName
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * #1071: the Users screen is reused when another server is picked, so one [UsersViewModel] loads
 * the users of server A and then of server B. A's load may still be waiting (its public users are a
 * network request) when B's finishes: it must not write A's users over B's afterwards.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UsersReloadTest {
    private val serverA = server("a", "Server A")
    private val serverB = server("b", "Server B")
    private val savedA = user("saved-a", serverA)
    private val savedB = user("saved-b", serverB)
    private val publicA = user("public-a", serverA)
    private val publicB = user("public-b", serverB)

    private val repository = TwoServers()
    private val lock = ProfileLock(fakeStore().role(), fakeStore().role(), Dispatchers.Unconfined)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `public users of the previous server that arrive late do not replace the new server's`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            repository.beforePublicUsers = { serverId -> if (serverId == serverA.id) gate.await() }
            val viewModel = UsersViewModel(repository, lock)

            viewModel.loadUsers() // server A: waits for its public users
            assertEquals("Server A", viewModel.state.value.serverName)
            repository.current = serverB
            viewModel.loadUsers() // server B: finishes
            gate.complete(Unit) // server A answers now

            assertShowsServerB(viewModel)
            assertEquals(emptyMap(), repository.imageTags)
        }

    @Test
    fun `a request of the previous server that ignores the cancellation still writes nothing`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            repository.beforePublicUsers = { serverId ->
                if (serverId == serverA.id) withContext(NonCancellable) { gate.await() }
            }
            val viewModel = UsersViewModel(repository, lock)

            viewModel.loadUsers()
            repository.current = serverB
            viewModel.loadUsers()
            gate.complete(Unit)

            assertShowsServerB(viewModel)
        }

    @Test
    fun `saved users of the previous server that arrive late do not replace the new server's`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            repository.beforeUsers = { serverId ->
                if (serverId == serverA.id) withContext(NonCancellable) { gate.await() }
            }
            val viewModel = UsersViewModel(repository, lock)

            viewModel.loadUsers() // server A: waits for its saved users
            repository.current = serverB
            viewModel.loadUsers()
            gate.complete(Unit)

            assertShowsServerB(viewModel)
        }

    @Test
    fun `a load on its own still shows the server's users and public users`() = runTest {
        val viewModel = UsersViewModel(repository, lock)

        viewModel.loadUsers()

        val state = viewModel.state.value
        assertEquals("Server A", state.serverName)
        assertEquals(listOf(savedA.copy(primaryImageTag = "new")), state.users)
        assertEquals(listOf(publicA), state.publicUsers)
        assertEquals(mapOf<UserId, String?>(savedA.id to "new"), repository.imageTags)
    }

    private fun assertShowsServerB(viewModel: UsersViewModel) {
        val state = viewModel.state.value
        assertEquals("Server B", state.serverName)
        assertEquals(listOf(savedB), state.users)
        assertEquals(listOf(publicB), state.publicUsers)
    }

    /**
     * Two servers, each with one saved and one public user. A's saved user has a new profile
     * picture on the server, so a load of A that runs to its end also writes a tag.
     */
    private inner class TwoServers : SetupRepository by unusedRepository() {
        var current: Server = serverA
        var beforeUsers: suspend (ServerId) -> Unit = {}
        var beforePublicUsers: suspend (ServerId) -> Unit = {}
        val imageTags = mutableMapOf<UserId, String?>()

        override val capabilities: ServerCapabilities = ServerCapabilities.ALL

        override suspend fun getCurrentServer(): Server = current

        override suspend fun getUsers(serverId: ServerId): List<User> {
            beforeUsers(serverId)
            return if (serverId == serverA.id) listOf(savedA) else listOf(savedB)
        }

        override suspend fun getPublicUsers(serverId: ServerId): List<User> {
            beforePublicUsers(serverId)
            return if (serverId == serverA.id) {
                listOf(savedA.copy(primaryImageTag = "new"), publicA)
            } else {
                listOf(savedB, publicB)
            }
        }

        override suspend fun updateUserImageTag(userId: UserId, tag: String?) {
            imageTags[userId] = tag
        }
    }

    private fun server(id: String, name: String) =
        Server(
            id = id.toServerId(),
            name = name,
            currentServerAddressId = null,
            currentUserId = null,
        )

    private fun user(id: String, server: Server) =
        User(id = id.toUserId(), name = id, serverId = server.id)

    /** Every call the test does not override fails. */
    private fun unusedRepository(): SetupRepository =
        fakeProxy(SetupRepository::class.java.classLoader, arrayOf(SetupRepository::class.java)) {
            _,
            method,
            _ ->
            throw UnsupportedOperationException(method.kotlinName)
        }
            as SetupRepository

    /** The lock's stores: this test has no profile with a PIN and never asks them. */
    private fun fakeStore() =
        FakeRoles(StoredUsers::class, UserLocks::class) { _, method, _ ->
            throw UnsupportedOperationException(method.kotlinName)
        }
}
