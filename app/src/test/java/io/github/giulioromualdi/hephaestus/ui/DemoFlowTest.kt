package io.github.giulioromualdi.hephaestus.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.giulioromualdi.hephaestus.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w430dp-h980dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DemoFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun openDemoProject() {
        ui.waitUntil(10_000) { ui.onAllNodes(hasText("Explore the demo, no account needed") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Explore the demo, no account needed").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("image-classifier").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("image-classifier", substring = true).onLast().performClick()
    }

    private fun waitFor(text: String) =
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun workspaceOverlaysVisibleRunsAndRunsCanBeFiltered() {
        openDemoProject()
        ui.onNodeWithText("Search panels (regex)").performTextInput("val/accuracy")
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("Chart val/accuracy, 4 runs", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Runs").performClick()
        waitFor("resnet50-baseline")
        ui.onAllNodesWithText("crashed").onFirst().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("resnet50-baseline").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("vit-distilled").assertExists()
        ui.onNodeWithText("Compare").performClick()
        waitFor("optimizer.weight_decay")
        ui.onNodeWithText("data.batch_size").assertDoesNotExist() // identical across runs
    }

    @Test
    fun favoriteProjectsAndPinnedPanelsStayOnTop() {
        ui.waitUntil(10_000) { ui.onAllNodes(hasText("Explore the demo, no account needed") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Explore the demo, no account needed").performClick()
        waitFor("text-summarizer")
        ui.onNodeWithContentDescription("Add text-summarizer to favorites").performClick()
        ui.onNodeWithText("★ Favorites").assertExists()
        ui.onAllNodesWithContentDescription("Remove text-summarizer from favorites").onFirst().assertExists()

        ui.onAllNodesWithText("image-classifier", substring = true).onLast().performClick()
        ui.onNodeWithText("Search panels (regex)").performTextInput("grad_norm")
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Pin optim/grad_norm").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Pin optim/grad_norm").performClick()
        ui.onNode(hasSetTextAction() and hasText("grad_norm")).performTextClearance()
        waitFor("📌 Pinned")
        ui.onAllNodesWithContentDescription("Unpin optim/grad_norm").onFirst().assertExists()
    }

    @Test
    fun chartsZoomWithTwoFingersAndResetOnDoubleTap() {
        openDemoProject()
        ui.onNodeWithText("Search panels (regex)").performTextInput("val/accuracy")
        val chart = hasContentDescription("Chart val/accuracy", substring = true)
        ui.waitUntil(10_000) { ui.onAllNodes(chart, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val node = ui.onNode(chart, useUnmergedTree = true)
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Full range"))

        // A one-finger vertical swipe belongs to the page, not to the chart.
        node.performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f) }
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Full range"))

        node.performTouchInput {
            pinch(Offset(centerX - 40f, centerY), Offset(left + 50f, centerY), Offset(centerX + 40f, centerY), Offset(right - 10f, centerY))
        }
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))
        ui.onNodeWithText("Reset zoom").assertExists()

        node.performTouchInput { doubleClick(center) }
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Full range"))

        node.performTouchInput {
            pinch(Offset(centerX, centerY - 20f), Offset(centerX, top + 2f), Offset(centerX, centerY + 20f), Offset(centerX, bottom - 2f))
        }
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))
    }

    /** Typing must not move the search field in its list: that drops focus and closes the keyboard. */
    @Test
    fun searchFieldsKeepFocusWhileTyping() {
        openDemoProject()
        ui.onNodeWithContentDescription("Back").performClick()
        waitFor("Jump back in") // recent projects disappear while searching, above the field
        val projects = ui.onNode(hasSetTextAction() and hasText("Search projects (regex)"))
        projects.performTextInput("i")
        ui.waitForIdle()
        ui.onNode(hasSetTextAction() and hasText("i")).assertIsFocused()
        ui.onNode(hasSetTextAction() and hasText("i")).performTextInput("m")
        ui.onNode(hasSetTextAction() and hasText("im")).assertIsFocused()

        ui.onAllNodesWithText("image-classifier", substring = true).onLast().performClick()
        ui.onNode(hasSetTextAction() and hasText("Search panels (regex)")).performTextInput("acc")
        ui.waitForIdle()
        ui.onNode(hasSetTextAction() and hasText("acc")).assertIsFocused()

        ui.onNodeWithText("Runs").performClick()
        ui.onNode(hasSetTextAction() and hasText("Search run names (regex)")).performTextInput("resnet")
        ui.mainClock.advanceTimeBy(1_000)
        ui.waitForIdle()
        ui.onNode(hasSetTextAction() and hasText("resnet")).assertIsFocused()
    }

    @Test
    fun sectionsPageThroughPanelsWithArrowsAndSwipes() {
        openDemoProject()
        waitFor("9 metrics")
        // Other tests may leave pinned panels above, so scroll to the section instead of assuming it is on screen.
        ui.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasContentDescription("Panels per page in val"))
        ui.onNodeWithContentDescription("Panels per page in val").performClick()
        ui.onNodeWithText("1 per page").performClick()
        val bar = { page: Int -> ui.onNodeWithContentDescription("val page $page of 3") }
        ui.waitForIdle() // the menu closes and the section turns into a pager
        bar(1).assertExists()
        ui.onNodeWithText("val/accuracy").assertExists()
        ui.onNodeWithText("val/loss").assertDoesNotExist()

        ui.onNodeWithContentDescription("val page 1 of 3").onChildren().filter(hasContentDescription("Next page")).onFirst().performClick()
        bar(2).assertExists()
        waitFor("val/loss")

        // A sideways swipe on a panel's title turns the page (on the plot it reads values instead).
        ui.onNodeWithText("val/loss").performTouchInput { swipeLeft() }
        bar(3).assertExists()
        waitFor("val/top5_accuracy")

        // Swiping elsewhere on the page changes tab, and the page size is remembered per project.
        ui.onNodeWithContentDescription("val page 3 of 3").performTouchInput { swipeLeft() }
        waitFor("Sort: Newest first")
        ui.onNodeWithText("Workspace").performClick()
        waitFor("1 per page")
    }

    /** The window loses focus to the browser and regains it on return; that is when Android allows clipboard reads. */
    private fun leaveAndReturn() {
        setWindowFocus(false)
        setWindowFocus(true)
    }

    /**
     * Changes window focus the way the system does, through the window's view root (a hidden API, as
     * Robolectric's ActivityController uses it), so every focus listener hears about it.
     */
    private fun setWindowFocus(focused: Boolean) {
        ui.runOnUiThread {
            val root = ReflectionHelpers.callInstanceMethod<Any>(ui.activity.window.decorView, "getViewRootImpl")
            val focus = ClassParameter.from(Boolean::class.javaPrimitiveType, focused)
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.S_V2) ReflectionHelpers.callInstanceMethod<Any>(root, "windowFocusChanged", focus)
            else ReflectionHelpers.callInstanceMethod<Any>(root, "windowFocusChanged", focus, ClassParameter.from(Boolean::class.javaPrimitiveType, false))
        }
        shadowOf(Looper.getMainLooper()).idle()
        ui.waitForIdle()
    }

    @Test
    fun copiedKeyIsOfferedOnlyAfterVisitingTheW_and_BPage() {
        val key = "0123456789abcdef0123456789abcdef01234567"
        val clipboard = ui.activity.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("key", key))
        ui.waitUntil(10_000) { ui.onAllNodes(hasText("Sign in with W&B") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        leaveAndReturn()
        ui.onNodeWithText("API key found in the clipboard", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Sign in with W&B").performClick()
        leaveAndReturn()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("API key found in the clipboard", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("0123••••4567").assertExists()
        ui.onNodeWithText("Sign in with the copied key").assertIsEnabled()
    }

    @Test
    fun runPageShowsOverviewLogsAndFileFolders() {
        openDemoProject()
        ui.onNodeWithText("Runs").performClick()
        waitFor("resnet50-mixup")
        ui.onNodeWithText("resnet50-mixup").performClick()
        waitFor("Mixup with alpha 0.2")
        ui.onNodeWithText("Logs").performClick()
        waitFor("Epoch")
        ui.onNodeWithText("Files").performClick()
        waitFor("checkpoints/")
        ui.onNodeWithText("checkpoints/").performClick()
        waitFor("model.safetensors")
        ui.onNodeWithContentDescription("Back").performClick()
        // Back returns to the Runs tab the run was opened from, not to the workspace.
        waitFor("Sort: Newest first")
        ui.onNodeWithText("Search panels (regex)").assertDoesNotExist()
    }
}
