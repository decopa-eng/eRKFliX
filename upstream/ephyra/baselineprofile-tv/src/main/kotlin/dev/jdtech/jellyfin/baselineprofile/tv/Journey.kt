package dev.jdtech.jellyfin.baselineprofile.tv

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice

const val PACKAGE_NAME = "nl.midasvo.findroid.ce"

private const val SCREEN_TIMEOUT_MS = 15_000L
private const val FOCUS_TIMEOUT_MS = 3_000L
private const val POLL_MS = 100L
private const val SETTLE_MS = 400L
private const val SETTLE_POLLS = 10

/** The show screen's seasons row (`ShowScreen.kt`), seen as a resource id. */
private const val SEASONS_TAG = "ce_show_seasons"

/** The movie screen (`MovieScreen.kt`), seen as a resource id. */
private const val MOVIE_TAG = "ce_movie_screen"

/** How many Home cards the journey opens at most to find a show and a movie. */
private const val MAX_CARDS = 12

/**
 * Starts the TV app and drives it with the D-pad as far as the device's state allows.
 *
 * TV has no touch, so the journey only moves focus and waits for the screen to change, instead of
 * finding things by text, which is translated and depends on the server. What it looks for are two
 * test tags: the movie screen and the show screen's seasons row.
 * - Logged in: Home's hero and first row, down every row, then open cards one by one, starting with
 *   the last row, until it has seen a movie and a show. On the first movie: down its page and back.
 *   On the first show: down to its seasons, open the first season, down its episodes, and back to
 *   Home. After the first movie or show it goes up a row, since a row holds one kind; after any
 *   other card it goes right, or up at the end of a row. It stops when a Back does not bring it
 *   home. When no card is a movie or a show the run still ends on Home; it just profiles less.
 * - Not logged in: the welcome screen only.
 *
 * Returns true when Home was reached.
 */
fun MacrobenchmarkScope.appJourney(): Boolean {
    pressHome()
    startActivityAndWait()

    // Home focuses its first card once the rows have loaded. The welcome screen focuses a button,
    // so tell them apart by the rows: Home has a scrollable list.
    if (!device.waitFor(SCREEN_TIMEOUT_MS) { hasFocus() && hasObject(By.scrollable(true)) }) {
        return false
    }
    device.waitForIdle()

    // Along the first row and back: the hero follows the focused card.
    repeat(3) { device.dpad { pressDPadRight() } }
    repeat(3) { device.dpad { pressDPadLeft() } }

    // Down every row until the screen stops changing (the last row).
    var rows = 0
    while (rows < 12 && device.dpad { pressDPadDown() }) rows++

    // Open the cards in turn, starting with the last row, until it has seen a movie (the movie
    // screen's tag) and a show (a screen with a seasons row). Every other screen opened on the way
    // (an episode, a second movie or show) is profiled too, and left with Back.
    var movieSeen = false
    var showSeen = false
    for (attempt in 0 until MAX_CARDS) {
        var found = false
        if (device.dpad { pressDPadCenter() }) {
            // A key pressed while the screen still loads can get lost: let it settle first.
            device.settle()
            var backs = 1
            if (device.hasObject(By.res(MOVIE_TAG))) {
                if (!movieSeen) {
                    // Down the movie's page; Back leaves it from any row.
                    repeat(2) { device.dpad { pressDPadDown() } }
                    movieSeen = true
                    found = true
                }
            } else if (!showSeen && device.openFirstSeason()) {
                // Down the season's episodes, then Back to the show and to Home.
                device.settle()
                repeat(3) { device.dpad { pressDPadDown() } }
                showSeen = true
                found = true
                backs = 2
            }
            // Not back on Home: stop, so the keys below don't open or play anything on that screen.
            if (!device.backToHome(backs)) break
            if (movieSeen && showSeen) break
        }
        // Home's rows each hold one kind ("Latest" movies, "Latest" shows): after a new kind, the
        // row above. Otherwise the next card, or the row above at the end of a row.
        val moved =
            if (found) device.dpad { pressDPadUp() } || device.dpad { pressDPadRight() }
            else device.dpad { pressDPadRight() } || device.dpad { pressDPadUp() }
        if (!moved) break
    }
    device.waitForIdle()
    return true
}

/**
 * On the screen of the card just opened, where focus is on the first button: moves down until focus
 * is in the seasons row and opens the first season. False when focus never gets there (not a show),
 * with the screen still open.
 */
private fun UiDevice.openFirstSeason(): Boolean {
    var downs = 0
    while (!hasObject(seasonsFocused)) {
        if (downs == 3 || !dpad { pressDPadDown() }) return false
        downs++
    }
    return dpad { pressDPadCenter() }
}

/**
 * Presses Back [backs] times and checks that the screen left is gone: false when a Back changed
 * nothing, or when the movie screen or a show's seasons row is still there.
 */
private fun UiDevice.backToHome(backs: Int): Boolean {
    repeat(backs) { if (!dpad { pressBack() }) return false }
    return !hasObject(By.res(MOVIE_TAG)) && !hasObject(By.res(SEASONS_TAG))
}

/** Waits until focus and the text on screen stay the same for a moment (at most a few seconds). */
private fun UiDevice.settle() {
    var last = snapshot()
    repeat(SETTLE_POLLS) {
        Thread.sleep(SETTLE_MS)
        val now = snapshot()
        if (now != null && now == last) return
        last = now
    }
}

/** The show screen's seasons row (`ShowScreen.kt`, a resource id), holding the focus. */
private val seasonsFocused = By.res(SEASONS_TAG).hasDescendant(By.focused(true))

/**
 * Presses a key and waits for the screen to change: the focused element or the text on screen.
 * Comparing only the focused element's bounds is not enough, because a TV list scrolls the focused
 * card into the same place on every row. Returns false when nothing changed within
 * [FOCUS_TIMEOUT_MS] (the end of a row or list, or a key the screen ignores).
 */
internal fun UiDevice.dpad(press: UiDevice.() -> Boolean): Boolean {
    val before = snapshot()
    press()
    val changed = waitFor(FOCUS_TIMEOUT_MS) { snapshot().let { it != null && it != before } }
    if (changed) waitForIdle()
    return changed
}

private fun UiDevice.waitFor(timeoutMs: Long, condition: UiDevice.() -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return true
        Thread.sleep(POLL_MS)
    }
    return false
}

private fun UiDevice.hasFocus(): Boolean = hasObject(By.pkg(PACKAGE_NAME).focused(true))

/** The focused element's bounds and the visible text, or null while the tree is changing. */
private fun UiDevice.snapshot(): String? =
    try {
        val focused = findObject(By.pkg(PACKAGE_NAME).focused(true))?.visibleBounds ?: return null
        val texts = findObjects(By.pkg(PACKAGE_NAME).textContains("")).map { it.text }
        "$focused $texts"
    } catch (_: StaleObjectException) {
        null
    }
