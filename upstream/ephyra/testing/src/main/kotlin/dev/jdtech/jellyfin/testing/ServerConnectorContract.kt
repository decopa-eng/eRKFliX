package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.domain.server.model.ServerException
import dev.jdtech.jellyfin.domain.server.port.QuickConnectApproval
import dev.jdtech.jellyfin.domain.server.port.ServerConnectException
import dev.jdtech.jellyfin.domain.server.port.ServerConnector
import dev.jdtech.jellyfin.domain.server.rule.isUnanswered
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

/**
 * The contract of [ServerConnector] (#771): finding the server of [ContractLibrary] and logging in
 * as [ContractLibrary.USER_NAME]. Quick Connect is tested only where the server type has it.
 */
abstract class ServerConnectorContract {
    abstract fun connector(): ServerConnector

    /** The address the server of [connector] answers at. */
    abstract val address: String

    /** An address where a server of this type answers every request with HTTP 500. */
    abstract val failingAddress: String

    /** An address where nothing answers: the connection is refused. */
    abstract val unreachableAddress: String

    private val library = ContractLibrary

    @Test
    fun `resolving an address gives the server's id and name`() = runTest {
        val resolved = connector().resolve(address)

        assertEquals(library.server.id, resolved.info.id)
        assertEquals(library.server.name, resolved.info.name)
        assertTrue(resolved.address.isNotBlank())
    }

    @Test
    fun `an address where nothing answers resolves to no server, without issues`() = runTest {
        val error =
            assertFailsWith<ServerConnectException> { connector().resolve(unreachableAddress) }

        assertTrue(error.issues.isEmpty(), "issues: ${error.issues}")
    }

    @Test
    fun `the right password logs in, and the session can be ended`() = runTest {
        val connector = connector()
        val user = connector.login(address, library.USER_NAME, library.PASSWORD)

        assertEquals(library.USER_NAME, user.name)
        assertEquals(library.server.id, user.serverId)
        assertTrue(user.accessToken.isNotBlank())
        assertTrue(connector.endSession(address, user.accessToken))
    }

    @Test
    fun `a wrong password is HTTP 401`() = runTest {
        val error =
            assertFailsWith<ServerException> {
                connector().login(address, library.USER_NAME, library.WRONG_PASSWORD)
            }

        assertEquals(401, assertIs<ServerException.HttpStatus>(error).status)
    }

    @Test
    fun `a failing server gives an error status`() = runTest {
        val error =
            assertFailsWith<ServerException> {
                connector().login(failingAddress, library.USER_NAME, library.PASSWORD)
            }

        assertIs<ServerException.HttpStatus>(error)
    }

    @Test
    fun `a login where nothing answers gives an unanswered failure`() = runTest {
        val error =
            assertFailsWith<ServerException> {
                connector().login(unreachableAddress, library.USER_NAME, library.PASSWORD)
            }

        assertTrue(error.isUnanswered(), "not unanswered: $error")
    }

    @Test
    fun `Quick Connect starts with a code that is not yet approved`() = runTest {
        val connector = connector()
        assumeTrue(connector.capabilities.quickConnect)
        assumeTrue(connector.quickConnectEnabled(address), "Quick Connect is off")

        val started = connector.startQuickConnect(address)

        assertTrue(started.code.isNotBlank())
        assertTrue(started.secret.isNotBlank())
        assertFalse(started.authenticated)
        assertFalse(connector.quickConnectState(address, started.secret).authenticated)
    }

    @Test
    fun `a signed in user approves the Quick Connect code of another device`() = runTest {
        val connector = connector()
        assumeTrue(connector.capabilities.quickConnect)
        assumeTrue(connector.quickConnectEnabled(address), "Quick Connect is off")
        val started = connector.startQuickConnect(address)
        val user = connector.login(address, library.USER_NAME, library.PASSWORD)

        val approval = connector.authorizeQuickConnect(address, user.accessToken, started.code)

        assertEquals(QuickConnectApproval.APPROVED, approval)
        assertTrue(connector.quickConnectState(address, started.secret).authenticated)
        val other = connector.loginWithQuickConnect(address, started.secret)
        assertEquals(library.USER_NAME, other.name)
        assertTrue(connector.endSession(address, other.accessToken))
        // Not asserted: in this test both "devices" are one client, and Jellyfin keeps one token
        // per device, so the approval may already have replaced this one.
        connector.endSession(address, user.accessToken)
    }

    @Test
    fun `a Quick Connect code no device waits with is unknown`() = runTest {
        val connector = connector()
        assumeTrue(connector.capabilities.quickConnect)
        assumeTrue(connector.quickConnectEnabled(address), "Quick Connect is off")
        val user = connector.login(address, library.USER_NAME, library.PASSWORD)

        val approval = connector.authorizeQuickConnect(address, user.accessToken, UNKNOWN_CODE)

        assertEquals(QuickConnectApproval.UNKNOWN_CODE, approval)
        assertTrue(connector.endSession(address, user.accessToken))
    }

    @Test
    fun `a server type without Quick Connect says it is off`() = runTest {
        val connector = connector()
        assumeFalse(connector.capabilities.quickConnect)

        assertFalse(connector.quickConnectEnabled(address))
    }

    @Test
    fun `a server type without public users lists none`() = runTest {
        val connector = connector()
        assumeFalse(connector.capabilities.publicUsers)

        assertTrue(connector.publicUsers(address).isEmpty())
    }

    @Test
    fun `a server type without a login disclaimer gives none`() = runTest {
        val connector = connector()
        assumeFalse(connector.capabilities.loginDisclaimer)

        assertNull(connector.loginDisclaimer(address))
    }

    private companion object {
        /** No code a server gives out: the fake counts up from 000001, Jellyfin draws at random. */
        const val UNKNOWN_CODE = "999999"
    }
}
