package dev.jdtech.jellyfin.player.local

import android.app.Application
import android.widget.Toast
import dev.jdtech.jellyfin.models.UiText
import javax.inject.Inject

/**
 * #969: the words the player's view model shows itself, so it needs no `Context`: the names it
 * gives tracks, and a message that outlives the screen.
 */
interface PlayerTexts {
    /** The name of an external subtitle file without a title. */
    val externalSubtitle: String

    /** What a track name says of a forced track (#451). */
    val forcedTrack: String

    /** Shows [text] for a while, over whatever is on screen. */
    fun showMessage(text: UiText)
}

/** [PlayerTexts] from the player's resources, with a long toast for a message. */
class AndroidPlayerTexts @Inject constructor(private val application: Application) : PlayerTexts {
    override val externalSubtitle: String
        get() = application.getString(R.string.external)

    override val forcedTrack: String
        get() = application.getString(R.string.ce_track_forced)

    override fun showMessage(text: UiText) {
        Toast.makeText(application, text.asString(application.resources), Toast.LENGTH_LONG).show()
    }
}
