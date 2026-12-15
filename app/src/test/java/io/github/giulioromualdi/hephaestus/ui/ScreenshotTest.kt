package io.github.giulioromualdi.hephaestus.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.giulioromualdi.hephaestus.MainActivity
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot regression test of the demo screens at 1080×1920, against the reference images in
 * app/src/test/screenshots:
 *
 *     pixi run screenshots-check   # fails when a screen no longer matches its image
 *     pixi run screenshots         # rewrites the images after an intended change
 *
 * Record and check on the same machine: rendering can differ slightly between machines.
 * A plain testDebugUnitTest walks the same screens without comparing them. It runs on API 34, unlike
 * the other UI tests, so it gets its own Robolectric sandbox: favorites and pins they leave behind in
 * shared state cannot reach these images.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {
    /** Pins "now" before the app starts, so relative times such as "3 d ago" never age the images. */
    @get:Rule(order = 0)
    val pinnedClock =
        object : ExternalResource() {
            override fun before() {
                clock = Clock.fixed(Instant.parse("2026-12-15T09:30:00Z"), ZoneOffset.UTC)
            }

            override fun after() {
                clock = Clock.systemUTC()
            }
        }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        ui.waitForIdle()
        val view = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(Canvas(bitmap)) }
        bitmap.captureRoboImage("$name.png")
    }

    private fun waitFor(text: String) =
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun demoScreens() {
        waitFor("Explore the demo, no account needed")
        ui.waitUntil(10_000) { ui.onAllNodes(hasText("Explore the demo, no account needed") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        shot("1-login")
        ui.onNodeWithText("Explore the demo, no account needed").performClick()
        waitFor("image-classifier")
        shot("2-projects")
        ui.onAllNodesWithText("image-classifier", substring = true).onLast().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("Chart ", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.mainClock.advanceTimeBy(2_000)
        shot("3-workspace")
        ui.onNodeWithText("Runs").performClick()
        waitFor("resnet50-mixup")
        shot("4-runs")
        ui.onNodeWithText("Compare").performClick()
        waitFor("optimizer.weight_decay")
        shot("5-compare")
        ui.onNodeWithText("Runs").performClick()
        waitFor("resnet50-mixup")
        ui.onNodeWithText("resnet50-mixup").performClick()
        waitFor("Mixup with alpha 0.2")
        shot("6-run-overview")
        ui.onNodeWithText("Logs").performClick()
        waitFor("Epoch")
        shot("7-run-logs")
    }
}
