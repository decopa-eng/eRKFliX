package dev.jdtech.jellyfin.baselineprofile

import android.graphics.Rect
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

const val PACKAGE_NAME = "nl.midasvo.findroid.ce"

private const val SCREEN_TIMEOUT_MS = 5_000L
private const val POLL_MS = 150L

/** How often [waitUntilStill] looks before it gives up waiting (about three seconds). */
private const val STILL_POLLS = 20

/** The show screen's seasons row (`ShowScreen.kt`), seen as a resource id. */
private const val SEASONS_TAG = "ce_show_seasons"

/** The movie screen (`MovieScreen.kt`), seen as a resource id. */
private const val MOVIE_TAG = "ce_movie_screen"

/** How long a screen just opened gets to show the movie screen's tag. */
private const val MOVIE_TIMEOUT_MS = 2_000L

/** How many Home cards the journey opens at most to find a show and a movie. */
private const val MAX_CARDS = 8

/** The smallest width and height of a card, in dp; a row's "more" arrow (48 dp) is smaller. */
private const val CARD_MIN_DP = 56

/**
 * Starts the app and drives it as far as the device's state allows.
 *
 * Text is translated and changes with the server, so this finds things by structure (the scrollable
 * list, the clickable cards in it) and by two test tags: the movie screen and the show screen's
 * seasons row.
 * - Logged in: Home rows, scroll, then open the first card of each Home row in turn (scrolling down
 *   once) until it has seen a movie and a show. On the first movie: scroll it and back. On the
 *   first show (its screen has a seasons row): open the first season, and back to Home. When no
 *   card is a movie or a show the run still ends on Home; it just profiles less.
 * - Not logged in: the setup screens are on screen instead; scroll what scrolls.
 *
 * Returns true when the logged-in journey ran, false when only the setup screens were seen.
 */
fun MacrobenchmarkScope.appJourney(): Boolean {
    pressHome()
    startActivityAndWait()

    val home = device.wait(Until.findObject(By.scrollable(true)), SCREEN_TIMEOUT_MS)
    if (home == null) {
        // Welcome / server setup: short screens. Let them settle and nudge them.
        device.waitForIdle()
        val x = device.displayWidth / 2
        repeat(2) { device.swipe(x, device.displayHeight * 3 / 4, x, device.displayHeight / 4, 20) }
        device.waitForIdle()
        return false
    }

    // Swipe the screen instead of flinging the found list: Home recomposes while its rows load
    // and a held UiObject2 goes stale.
    device.waitForIdle()
    repeat(2) { swipeVertical(up = true) }
    device.waitForIdle()
    repeat(2) { swipeVertical(up = false) }
    device.waitForIdle()

    // The first card of each Home row in turn (the hero, then a movie, an episode or a show) until
    // it has seen a movie and a show with its first season. Every other card's screen is profiled
    // on the way. When the rows on screen are done, scroll down once and go on with the rows below
    // the last one opened.
    var movieSeen = false
    var showSeen = false
    var index = 0
    var top = 0
    var swiped = false
    var opened = 0
    while (opened < MAX_CARDS && !(movieSeen && showSeen)) {
        if (!openHomeCard(index, top)) {
            if (swiped) break
            // The swipe moves the list up by half the screen. Rows below the last one opened,
            // including one that was too clipped at the bottom to count, now start lower than
            // where that row lands; half a card of margin covers the swipe's touch slop.
            val lastTop = homeCards(top = 0).lastOrNull()?.visibleBounds?.top ?: 0
            swipeVertical(up = true)
            top = lastTop - device.displayHeight / 2 + minCardPx() / 2
            swiped = true
            index = 0
            continue
        }
        opened++
        index++
        if (device.wait(Until.hasObject(By.res(MOVIE_TAG)), MOVIE_TIMEOUT_MS)) {
            // The tag is there while the movie still loads; its page scrolls once it has loaded.
            if (!movieSeen && device.wait(Until.hasObject(movieLoaded), SCREEN_TIMEOUT_MS)) {
                swipeVertical(up = true)
                movieSeen = true
            }
        } else if (!showSeen && openFirstSeason()) {
            showSeen = true
            back()
        }
        back()
        // A click that opened nothing, and its Back left the app: stop rather than tap elsewhere.
        if (device.currentPackageName != PACKAGE_NAME) break
    }
    return true
}

private fun MacrobenchmarkScope.back() {
    device.pressBack()
    device.waitForIdle()
}

private fun MacrobenchmarkScope.swipeVertical(up: Boolean) {
    val x = device.displayWidth / 2
    val high = device.displayHeight / 4
    val low = device.displayHeight * 3 / 4
    if (up) device.swipe(x, low, x, high, 25) else device.swipe(x, high, x, low, 25)
    device.waitForIdle()
    waitUntilStill()
}

/**
 * Waits until the app's clickable elements stop moving: a swipe flings on, and a tap on a list that
 * still moves only stops it instead of opening the card.
 */
private fun MacrobenchmarkScope.waitUntilStill() {
    var last: List<Rect>? = null
    repeat(STILL_POLLS) {
        val now =
            try {
                device.findObjects(By.pkg(PACKAGE_NAME).clickable(true)).map { it.visibleBounds }
            } catch (_: StaleObjectException) {
                null
            }
        if (now != null && now == last) return
        last = now
        Thread.sleep(POLL_MS)
    }
}

/**
 * Opens the first card of Home's row number [index], counting the rows that start at or below [top]
 * on screen; false if there is none. Only the app's own list: never a list of the launcher.
 */
private fun MacrobenchmarkScope.openHomeCard(index: Int, top: Int): Boolean = clickRetrying {
    homeCards(top).getOrNull(index)
}

/**
 * The first card of each Home row on screen that starts at or below [top], top to bottom. Empty
 * when the tree changed while it looked.
 */
private fun MacrobenchmarkScope.homeCards(top: Int): List<UiObject2> {
    // Home's list is the tallest of its scrollables: each row and the hero scroll sideways.
    val lists = By.pkg(PACKAGE_NAME).scrollable(true)
    if (!device.wait(Until.hasObject(lists), SCREEN_TIMEOUT_MS)) return emptyList()
    return try {
        val list = device.findObjects(lists).maxByOrNull { it.visibleBounds.height() }
        list?.findObjects(By.clickable(true))?.filter {
            isCard(it) &&
                it.visibleBounds.left < device.displayWidth / 4 &&
                it.visibleBounds.top >= top
        } ?: emptyList()
    } catch (_: StaleObjectException) {
        emptyList()
    }
}

/**
 * On a show screen: scrolls the seasons row into view and opens its first season. False, without
 * leaving the screen, when it has no seasons row (not a show, or a show without seasons).
 */
private fun MacrobenchmarkScope.openFirstSeason(): Boolean {
    // The row is below the header and the buttons: scroll until it is on screen.
    var seen = device.wait(Until.hasObject(By.res(SEASONS_TAG)), SCREEN_TIMEOUT_MS)
    var swipes = 0
    while (!seasonsOnScreen() && swipes < 4) {
        swipeVertical(up = true)
        swipes++
        seen = seen || device.hasObject(By.res(SEASONS_TAG))
    }
    if (!seen) return false
    return clickRetrying {
        device.findObject(By.res(SEASONS_TAG))?.findObjects(By.clickable(true))?.firstOrNull {
            isCard(it)
        }
    }
}

private fun MacrobenchmarkScope.seasonsOnScreen(): Boolean =
    try {
        val row = device.findObject(By.res(SEASONS_TAG))
        row != null && row.visibleBounds.height() > device.displayHeight / 6
    } catch (_: StaleObjectException) {
        false
    }

/**
 * A card, not a button, a line of text or the edge of the next hero card peeking in: tall and wide
 * enough.
 */
private fun MacrobenchmarkScope.isCard(node: UiObject2): Boolean {
    val min = minCardPx()
    return node.visibleBounds.height() > min && node.visibleBounds.width() > min
}

private fun MacrobenchmarkScope.minCardPx(): Int =
    CARD_MIN_DP * device.displayWidth / device.displaySizeDp.x

/** The movie screen once its movie has loaded: the page scrolls. */
private val movieLoaded = By.res(MOVIE_TAG).hasDescendant(By.scrollable(true))

/**
 * Clicks what [find] returns, again when the tree changed under it. False when it found nothing.
 */
private fun MacrobenchmarkScope.clickRetrying(find: () -> UiObject2?): Boolean {
    repeat(3) {
        try {
            val target = find() ?: return false
            target.click()
            device.waitForIdle()
            return true
        } catch (_: StaleObjectException) {
            device.waitForIdle()
        }
    }
    return false
}
