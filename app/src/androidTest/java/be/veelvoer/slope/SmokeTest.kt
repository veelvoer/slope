package be.veelvoer.slope

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * End-to-end tour on a real emulator: demo day -> day view -> full map -> run sheet -> profile -> settings.
 * Screenshots go to the app's external files dir (CI pulls them). Run: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir by lazy { File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() } }

    private fun shot(name: String) {
        rule.waitForIdle()
        // shell-owned file in /sdcard/Download survives the app being uninstalled after the test
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("mkdir -p /sdcard/Download/shots").close()
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/Download/shots/$name.png").let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { st -> st.readBytes() } }
    }
    private fun s(id: Int) = ctx.getString(id)
    private fun scrollTo(m: SemanticsMatcher) = rule.onNode(hasScrollAction()).performScrollToNode(m)
    private fun waitFor(m: SemanticsMatcher, ms: Long = 120_000) = rule.waitUntil(ms) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }

    @Test fun tour() {
        waitFor(hasText(s(R.string.empty_title)), 30_000)
        shot("01-home-empty")
        rule.onNodeWithContentDescription(s(R.string.demo_mode)).performClick()
        shot("02-demo-dialog")
        rule.onNodeWithText(s(R.string.start)).performClick()
        waitFor(hasText(s(R.string.top_speed)), 30_000)
        rule.onNodeWithText(s(R.string.hold_to_stop)).assertIsDisplayed() // stop must never be scrolled away
        shot("03-recording")
        // demo day finishes by itself and opens the day view
        waitFor(hasText(s(R.string.vertical_down)), 180_000)
        shot("04-day-top")
        scrollTo(hasText(s(R.string.open_map)))
        shot("05-day-map-card")
        rule.onNodeWithText(s(R.string.open_map)).performClick()
        waitFor(hasText(s(R.string.whole_day)), 30_000)
        Thread.sleep(4000) // let tiles / track render
        shot("06-full-map")
        rule.onNodeWithText(s(R.string.run_n).format(2)).performClick()
        Thread.sleep(12000)
        shot("07-map-run2")
        rule.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(60f) }
        Thread.sleep(3000)
        shot("07b-map-scrub")
        rule.onNodeWithContentDescription(s(R.string.back)).performClick()
        scrollTo(hasText(s(R.string.run_n).format(1)))
        rule.onNodeWithText(s(R.string.run_n).format(1)).performClick()
        Thread.sleep(1500)
        shot("08-run-sheet")
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        rule.waitForIdle()
        rule.onNodeWithContentDescription(s(R.string.back)).performClick()
        waitFor(hasText(s(R.string.app_name)), 10_000)
        shot("09-home-with-day")
        rule.onNodeWithContentDescription(s(R.string.profile)).performClick()
        waitFor(hasText(s(R.string.total_vertical)), 20_000)
        shot("10-profile")
        rule.onNodeWithContentDescription(s(R.string.back)).performClick()
        rule.onNodeWithContentDescription(s(R.string.settings)).performClick()
        waitFor(hasText(s(R.string.appearance)), 10_000)
        shot("11-settings")
    }
}
