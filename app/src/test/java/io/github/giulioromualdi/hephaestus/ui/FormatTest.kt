package io.github.giulioromualdi.hephaestus.ui

import io.github.giulioromualdi.hephaestus.data.Point
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class FormatTest {
    private fun points(vararg v: Double) = v.mapIndexed { i, value -> Point(i.toDouble(), i.toLong(), value) }

    @Test
    fun emaSmoothingIsDebiasedAndIdentityAtZero() {
        val raw = points(10.0, 0.0, 10.0, 0.0)
        assertSame(raw, smooth(raw, 0f))
        val s = smooth(raw, 0.6f).map { it.value }
        assertEquals(10.0, s[0], 1e-9) // debiasing keeps the first sample instead of pulling it to 0
        assertEquals(2.4 / 0.64, s[1], 1e-6)
        assertEquals(raw.map { it.x }, smooth(raw, 0.6f).map { it.x })
    }

    @Test
    fun niceTicksCoverTheRangeWithRoundSteps() {
        assertEquals(listOf(0.0, 2.5, 5.0, 7.5, 10.0), niceTicks(0.0, 10.0, 4))
        assertEquals(listOf(-0.25, 0.0, 0.25), niceTicks(-0.3, 0.3, 2))
        assertEquals(listOf(3.0), niceTicks(3.0, 3.0))
        // Values that differ only in the last bit used to loop forever.
        assertEquals(listOf(0.1, 0.10000000000000002), niceTicks(0.1, 0.10000000000000002))
        assertTrue(niceTicks(0.0, 1e300, 4).size <= 18)
    }

    @Test
    fun valuesAndDurationsAreCompact() {
        assertEquals("51.5k", formatValue(51_500.0))
        assertEquals("5.58B", formatValue(5_577_506_816.0))
        assertEquals("-0.0123", formatValue(-0.0123))
        assertEquals("2", formatValue(2.0))
        assertEquals("5000", formatValue(5_000.0)) // was "5": zeros of an integer were trimmed
        assertEquals("100", formatValue(100.0))
        assertEquals("0.5", formatValue(0.5))
        assertEquals("1.20e-05", formatValue(1.2e-5))
        assertEquals("17h 13m", formatDuration(62_006.35))
        assertEquals("3 h ago", relativeTime("2026-12-13T06:00:00Z", Instant.parse("2026-12-13T09:30:00Z")))
        assertEquals("1.5 MB", formatBytes(1_572_864))
    }

    @Test
    fun chartLookupAndPanelHelpers() {
        val p = points(1.0, 2.0, 3.0, 4.0)
        assertEquals(2L, nearest(p, 2.4)?.step)
        assertEquals(3L, nearest(p, 99.0)?.step)
        assertEquals("train", sectionOf("train/loss"))
        assertEquals("Charts", sectionOf("epoch"))
        assertTrue(panelFilter("loss|acc")("val/accuracy"))
        assertTrue(panelFilter("(unclosed")("a(unclosed"))
        assertEquals("plain", stripAnsi("\u001b[1mplain\u001b[0m"))
    }

    @Test
    fun runLabelsDropTheSharedPrefixAtASeparator() {
        assertEquals(listOf("…lr3", "…lr12"), shortLabels(listOf("imagenet_resnet50_cosine_lr3", "imagenet_resnet50_cosine_lr12")))
        assertEquals(listOf("…run1", "…run12"), shortLabels(listOf("experiment_v2_run1", "experiment_v2_run12")))
        assertEquals(listOf("baseline", "mixup"), shortLabels(listOf("baseline", "mixup")))
        assertEquals(listOf("only-one-run"), shortLabels(listOf("only-one-run")))
    }

    @Test
    fun zoomKeepsTheAnchorAndStaysInsideTheData() {
        // Zoom 2x around 50 on [0, 100]: the anchor keeps its place.
        assertEquals(25.0 to 75.0, zoomAxis(0.0, 100.0, 50.0, 2f, 0.0, 0.0, 100.0, 1.0))
        // Near an edge the range slides back inside the limits instead of leaving the data.
        assertEquals(0.0 to 50.0, zoomAxis(0.0, 100.0, 0.0, 2f, -10.0, 0.0, 100.0, 1.0))
        // Zooming out past the full range snaps to it; zooming in stops at the minimum span.
        assertEquals(0.0 to 100.0, zoomAxis(20.0, 80.0, 50.0, 0.3f, 0.0, 0.0, 100.0, 1.0))
        val (a, b) = zoomAxis(40.0, 60.0, 50.0, 1000f, 0.0, 0.0, 100.0, 5.0)
        assertEquals(5.0, b - a, 1e-9)
    }

    @Test
    fun commitLinksForCommonForges() {
        assertEquals("https://github.com/o/r/commit/abc", githubCommit("git@github.com:o/r.git", "abc"))
        assertEquals("https://github.com/o/r/commit/abc", githubCommit("https://github.com/o/r.git", "abc"))
        assertNull(githubCommit("https://example.test/r.git", "abc"))
    }
}
