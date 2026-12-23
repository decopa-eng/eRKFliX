package dev.jdtech.jellyfin

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.StateRestorationTester
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #387: rotating or switching the theme recreates the activity. An open search must stay open, not
 * fall back to the library grid with the query left in the collapsed bar.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class SearchExpandedTest {
    @Test
    fun openSearchSurvivesRecreation() =
        runAndroidComposeUiTest<ComponentActivity> {
            val restorationTester = StateRestorationTester(this)
            lateinit var searchExpanded: MutableState<Boolean>
            restorationTester.setContent { searchExpanded = rememberSearchExpanded() }

            runOnIdle { searchExpanded.value = true }
            restorationTester.emulateSaveAndRestore()

            runOnIdle { assertTrue(searchExpanded.value) }
        }
}
