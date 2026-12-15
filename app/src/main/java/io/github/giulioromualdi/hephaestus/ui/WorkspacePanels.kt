package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.AxisKind
import io.github.giulioromualdi.hephaestus.data.ChartSettings
import io.github.giulioromualdi.hephaestus.data.Point
import kotlinx.coroutines.launch

/** What every panel of one workspace needs to draw itself. */
internal class PanelScope(val session: ProjectSession, val runIds: List<String>, val settings: ChartSettings, val expand: (Panel) -> Unit)

/** A panel that requests its history (with [batch], fetched together) once it is composed. */
@Composable
private fun PanelSlot(ps: PanelScope, panel: Panel, batch: List<String>, pinned: Set<String>, togglePin: ((String) -> Unit)?) {
    if (panel is Panel.Line)
        LaunchedEffect(panel.key, ps.runIds, ps.settings.xAxis, ps.settings.samples, ps.session.revision) {
            ps.session.ensureHistory(ps.runIds, (listOf(panel.key) + batch).distinct(), ps.settings)
        }
    PanelCard(ps.session, ps.runIds, ps.settings, panel, panel.key in pinned, togglePin?.let { { it(panel.key) } }, ps.expand)
}

internal fun LazyGridScope.panelItems(ps: PanelScope, panels: List<Panel>, section: String, pinned: Set<String>, togglePin: ((String) -> Unit)?) {
    // Each panel asks for the line plots of its whole section; requests are deduplicated and batched per run.
    val batch = panels.filterIsInstance<Panel.Line>().map { it.key }.take(MAX_BATCH)
    items(panels, key = { "panel-$section-" + it.javaClass.simpleName + it.key }) { panel -> PanelSlot(ps, panel, batch, pinned, togglePin) }
}

/**
 * A section shown [perPage] panels at a time. Swipe sideways (outside the plot area, where a drag
 * reads values) or use the page bar to move; only the visible page loads its history.
 */
internal fun LazyGridScope.pagedPanels(ps: PanelScope, panels: List<Panel>, perPage: Int, section: String, pinned: Set<String>, togglePin: ((String) -> Unit)?) =
    item(span = { GridItemSpan(maxLineSpan) }, key = "pages-$section-$perPage") {
        val pages = panels.chunked(perPage)
        val pager = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HorizontalPager(pager, pageSpacing = 16.dp, verticalAlignment = Alignment.Top) { i ->
                val page = pages.getOrNull(i).orEmpty()
                val batch = page.filterIsInstance<Panel.Line>().map { it.key }
                BoxWithConstraints {
                    val columns = if (ps.settings.columns > 0) ps.settings.columns else (maxWidth / PANEL_WIDTH).toInt().coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (row in page.chunked(columns))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (panel in row) Box(Modifier.weight(1f)) { PanelSlot(ps, panel, batch, pinned, togglePin) }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                    }
                }
            }
            PageBar(section, pager.currentPage, pages.size) { scope.launch { pager.animateScrollToPage(it) } }
        }
    }

/** ‹ • • ● • › under a paged section: arrows, and a dot per page (or "3 / 14" when there are many). */
@Composable
private fun PageBar(section: String, current: Int, count: Int, go: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = "$section page ${current + 1} of $count" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { go(current - 1) }, enabled = current > 0, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous page")
        }
        if (count <= 8)
            for (i in 0 until count) {
                val color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(Modifier.size(24.dp).clickable { go(i) }, contentAlignment = Alignment.Center) { Dot(color, if (i == current) 9 else 7) }
            }
        else Text("${current + 1} / $count", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
        IconButton(onClick = { go(current + 1) }, enabled = current < count - 1, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next page")
        }
    }
}

@Composable
private fun PanelCard(
    session: ProjectSession,
    runIds: List<String>,
    settings: ChartSettings,
    panel: Panel,
    pinned: Boolean,
    togglePin: (() -> Unit)?,
    expand: (Panel) -> Unit,
) {
    SoftCard {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    panel.key.removePrefix("system."),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
                togglePin?.let { pin ->
                    IconButton(onClick = pin, Modifier.size(36.dp).semantics { contentDescription = (if (pinned) "Unpin " else "Pin ") + panel.key }) {
                        Text("📌", Modifier.alpha(if (pinned) 1f else 0.35f), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (panel !is Panel.Media)
                    IconButton(onClick = { expand(panel) }, Modifier.size(36.dp)) {
                        Text("⤢", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { contentDescription = "Expand ${panel.key}" })
                    }
            }
            Box(Modifier.padding(end = 8.dp)) {
                when (panel) {
                    is Panel.Media -> MediaPanel(session, runIds, panel.key, panel.type)
                    else -> PanelChart(session, runIds, settings, panel, 170.dp, zoomable = true, legendLimit = 4)
                }
            }
        }
    }
}

@Composable
internal fun PanelChart(
    session: ProjectSession,
    runIds: List<String>,
    settings: ChartSettings,
    panel: Panel,
    height: androidx.compose.ui.unit.Dp,
    zoomable: Boolean,
    legendLimit: Int,
    smoothing: Float = settings.smoothing,
    logY: Boolean = settings.logY,
) {
    val system = panel is Panel.System
    val labels = rememberRunLabels(runIds) { id -> session.run(id)?.name ?: id }
    val lines =
        runIds.mapNotNull { id ->
            val points: List<Point> =
                if (system) session.system[id]?.value?.get(panel.key) ?: return@mapNotNull null
                else session.history[session.historyKey(id, panel.key, settings)] ?: return@mapNotNull null
            ChartLine(id, labels[id] ?: id, runColor(session.color(id)), points)
        }
    val busy = !system && runIds.any { session.historyBusy[session.historyKey(it, panel.key, settings)] == true }
    val error = if (system) null else runIds.firstNotNullOfOrNull { session.historyErrors[session.historyKey(it, panel.key, settings)] }
    Column {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        error?.let { ErrorLine(it) }
        if (lines.isEmpty() && (busy || error != null)) Spacer(Modifier.height(height))
        else
            LineChart(
                lines,
                if (system) AxisKind.RUNTIME else settings.xAxis.kind,
                smoothing,
                logY,
                settings.showRaw,
                panel.key,
                height = height,
                zoomable = zoomable,
                legendLimit = legendLimit,
            )
    }
}
