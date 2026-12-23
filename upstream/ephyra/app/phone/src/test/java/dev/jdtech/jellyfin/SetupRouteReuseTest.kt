package dev.jdtech.jellyfin

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.jdtech.jellyfin.navigation.navigateOrReuse
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * #1071: the Servers and Add server screens open the Users screen with [navigateOrReuse], as the
 * Users screen opens the server list. These are the walks between the two, on a back stack with the
 * app's routes: what the stack holds afterwards is what Back goes through.
 *
 * It tests [navigateOrReuse], which the entries in `NavigationRoot.kt` call; it does not see which
 * call an entry makes.
 */
class SetupRouteReuseTest {
    private fun stackOf(vararg routes: NavKey) = NavBackStack(*routes)

    @Test
    fun pickingAServerGoesBackToTheUsersScreenThatOpenedTheList() {
        val stack = stackOf(UsersRoute)

        repeat(4) {
            stack.navigateOrReuse(ServersRoute) // "change server"
            stack.navigateOrReuse(UsersRoute) // a server picked
        }

        assertEquals(listOf<NavKey>(UsersRoute), stack.toList())
    }

    @Test
    fun whatIsBelowTheUsersScreenStays() {
        val settings = SettingsRoute(indexes = listOf(1))
        val stack = stackOf(HomeRoute, settings, UsersRoute)

        stack.navigateOrReuse(ServersRoute)
        stack.navigateOrReuse(UsersRoute)

        assertEquals(listOf(HomeRoute, settings, UsersRoute), stack.toList())
    }

    @Test
    fun aServerAddedFromTheListEndsOnTheSameUsersScreen() {
        val stack = stackOf(UsersRoute)

        stack.navigateOrReuse(ServersRoute)
        stack.add(AddServerRoute)
        stack.navigateOrReuse(UsersRoute) // the server was added

        assertEquals(listOf<NavKey>(UsersRoute), stack.toList())
    }

    @Test
    fun theLoginScreenAboveTheUsersScreenGoesWithTheServerList() {
        val stack = stackOf(UsersRoute)

        stack.add(LoginRoute())
        stack.navigateOrReuse(ServersRoute) // "change server" on the login screen
        stack.navigateOrReuse(UsersRoute)

        assertEquals(listOf<NavKey>(UsersRoute), stack.toList())
    }

    @Test
    fun withoutAUsersScreenBelowTheServerListStaysUnderTheNewOne() {
        // First run (Welcome, Servers) and Home's "Manage servers" (Home, Servers).
        val firstRun = stackOf(WelcomeRoute, ServersRoute, AddServerRoute)
        firstRun.navigateOrReuse(UsersRoute)
        assertEquals(
            listOf(WelcomeRoute, ServersRoute, AddServerRoute, UsersRoute),
            firstRun.toList(),
        )

        val fromHome = stackOf(HomeRoute, ServersRoute)
        repeat(3) {
            fromHome.navigateOrReuse(UsersRoute)
            fromHome.navigateOrReuse(ServersRoute)
        }
        fromHome.navigateOrReuse(UsersRoute)
        assertEquals(listOf(HomeRoute, ServersRoute, UsersRoute), fromHome.toList())
    }
}
