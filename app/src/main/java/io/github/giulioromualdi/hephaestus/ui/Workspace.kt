package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.ChartSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Internal section ids; a key prefix never starts with '#', so they cannot clash with metric sections. */
private const val SYSTEM = "#system"
private const val PINNED = "#pinned"
private const val LIVE_PERIOD_MS = 30_000L

internal val PANEL_WIDTH = 330.dp

/** Most line plots requested together when one panel of a section scrolls into view. */
internal const val MAX_BATCH = 96

/** Section of a key: the prefix before the first '/', as W&B groups panels. */
internal fun sectionOf(key: String) = if ('/' in key) key.substringBefore('/') else "Charts"

internal fun panelFilter(query: String): (String) -> Boolean {
    val text = query.trim()
    if (text.isEmpty()) return { true }
    val regex = runCatching { Regex(text, RegexOption.IGNORE_CASE) }.getOrNull()
    return { key -> regex?.containsMatchIn(key) ?: key.contains(text, ignoreCase = true) }
}

internal sealed interface Panel {
    val key: String

    data class Line(override val key: String) : Panel

    data class Media(override val key: String, val type: String) : Panel

    data class System(override val key: String) : Panel
}

/**
 * A W&B-style workspace for [runIds]: panels grouped in collapsible sections by key prefix,
 * a panel search, workspace settings and optional live refresh. [header] adds items above.
 * A section with a page size from [pageSizes] shows that many panels at a time, swiping sideways.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Workspace(
    session: ProjectSession,
    runIds: List<String>,
    settings: ChartSettings,
    onSettings: (ChartSettings) -> Unit,
    scope: String,
    pinned: Set<String> = emptySet(),
    togglePin: (String) -> Unit = {},
    pageSizes: Map<String, Int> = emptyMap(),
    setPageSize: (section: String, size: Int) -> Unit = { _, _ -> },
    header: LazyGridScope.() -> Unit = {},
) {
    val revision = session.revision
    LaunchedEffect(runIds, revision) { session.ensureKeys(runIds) }
    val keyStates = runIds.map { session.keys[it] }
    val numeric = remember(keyStates) { keyStates.flatMap { it?.value?.numeric.orEmpty() }.distinct().sorted() }
    val media = remember(keyStates) { keyStates.flatMap { it?.value?.media?.entries.orEmpty() }.associate { it.key to it.value } }
    val keysBusy = keyStates.any { it == null || it.busy }
    val keysError = keyStates.firstNotNullOfOrNull { it?.error }

    var search by rememberSaveable(scope) { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf<Panel?>(null) }
    val running = runIds.any { session.run(it)?.running == true }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(session.live, running, runIds) {
        if (session.live && running)
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    delay(LIVE_PERIOD_MS)
                    session.refresh(runIds.filter { session.run(it)?.running == true })
                }
            }
    }

    val panels: List<Panel> =
        remember(numeric, media) {
            (numeric.map { Panel.Line(it) } + media.map { Panel.Media(it.key, it.value) }).sortedBy { it.key.lowercase() }
        }
    val sections = remember(panels) { panels.groupBy { sectionOf(it.key) }.toSortedMap(compareBy({ it != "Charts" }, { it.lowercase() })) }
    val systemKeys =
        runIds.flatMap { session.system[it]?.value?.keys.orEmpty() }.distinct().sorted().map { Panel.System(it) }
    val matcher = remember(search) { panelFilter(search) }

    if (showSettings) SettingsDialog(settings, numeric, onSettings) { showSettings = false }
    fullscreen?.let { panel -> FullscreenPanel(session, runIds, settings, panel, numeric) { fullscreen = null } }

    val ps = PanelScope(session, runIds, settings) { fullscreen = it }
    fun LazyGridScope.section(name: String, list: List<Panel>, title: String = name, defaultOpen: Boolean = true, pins: Set<String> = pinned, pin: ((String) -> Unit)? = togglePin) {
        val open = session.expanded["$scope|$name"] ?: defaultOpen
        val perPage = pageSizes[name] ?: 0
        sectionHeader(name, title, list.size, open, perPage, { setPageSize(name, it) }) { session.expanded["$scope|$name"] = !open }
        if (!open) return
        if (perPage in 1 until list.size) pagedPanels(ps, list, perPage, name, pins, pin)
        else panelItems(ps, list, name, pins, pin)
    }

    Column(Modifier.fillMaxSize()) {
        // Outside the grid, so typing never recreates the field (that would close the keyboard)
        // and the search stays reachable while scrolling.
        Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(search, { search = it }, "Search panels (regex)", Modifier.weight(1f))
            IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Workspace settings") }
            IconButton(onClick = { session.refresh(runIds) }) { Icon(Icons.Default.Refresh, "Refresh") }
        }
        // Pulling down refreshes, like most Android lists.
        PullToRefreshBox(keysBusy && runIds.isNotEmpty(), { session.refresh(runIds) }, Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = if (settings.columns > 0) GridCells.Fixed(settings.columns) else GridCells.Adaptive(PANEL_WIDTH),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            header()
            item(span = { GridItemSpan(maxLineSpan) }, key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Muted(
                            "${numeric.size} metrics · ${media.size} media · x: ${settings.xAxis.label}" +
                                if (settings.smoothing > 0) " · smoothing ${"%.2f".format(settings.smoothing)}" else "",
                            Modifier.weight(1f),
                        )
                        if (running)
                            FilterChip(
                                session.live,
                                { session.live = !session.live },
                                label = { Text("Live") },
                                leadingIcon = { Dot(if (session.live) stateColor("running") else MaterialTheme.colorScheme.outline, 8) },
                                modifier = Modifier.height(28.dp).semantics { contentDescription = "Refresh running runs every 30 seconds" },
                            )
                    }
                    if (keysBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    keysError?.let { ErrorLine(it) }
                    if (runIds.isEmpty()) EmptyState("👀", "No runs on the charts", "Open the Runs tab and tap the colored dots to choose which runs to plot.")
                }
            }
            if (search.isNotBlank()) {
                val hits = panels.filter { matcher(it.key) }
                item(span = { GridItemSpan(maxLineSpan) }, key = "search-head") { SectionTitle("${hits.size} matching panels") }
                panelItems(ps, hits, "search", pinned, togglePin)
            } else {
                val pins = panels.filter { it.key in pinned }
                if (pins.isNotEmpty()) section(PINNED, pins, title = "📌 Pinned")
                // Panels load only when scrolled into view, so open sections cost nothing up front.
                for ((name, list) in sections) section(name, list)
                section(SYSTEM, systemKeys, title = "System", defaultOpen = false, pins = emptySet(), pin = null)
                if (session.expanded["$scope|$SYSTEM"] == true)
                    item(span = { GridItemSpan(maxLineSpan) }, key = "system-load") {
                        LaunchedEffect(runIds, revision) { session.ensureSystem(runIds) }
                        val states = runIds.map { session.system[it] }
                        if (states.any { it?.busy == true }) LinearProgressIndicator(Modifier.fillMaxWidth())
                        states.firstNotNullOfOrNull { it?.error }?.let { ErrorLine(it) }
                        if (states.all { it?.value?.isEmpty() == true }) EmptyState("🖥️", "No system metrics", "These runs did not record GPU or CPU usage.")
                    }
            }
        }
        }
    }
}

private val PAGE_SIZES = listOf(1, 2, 3, 4, 6, 0)

private fun LazyGridScope.sectionHeader(id: String, name: String, count: Int, open: Boolean, perPage: Int, setPerPage: (Int) -> Unit, toggle: () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }, key = "section-$id") {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = toggle).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (open) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (open) "Collapse" else "Expand")
            Spacer(Modifier.width(4.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (count > 1 && open) PageSizeMenu(name, perPage, setPerPage)
            if (count > 0) Pill("$count")
        }
    }

/** "All ▾" or "2 per page ▾": how many panels of a section are shown at once. */
@Composable
private fun PageSizeMenu(section: String, perPage: Int, set: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.heightIn(min = 36.dp).semantics { contentDescription = "Panels per page in $section" },
        ) {
            Text(if (perPage > 0) "$perPage per page" else "All", style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            for (n in PAGE_SIZES)
                DropdownMenuItem(
                    text = { Text(if (n > 0) "$n per page" else "All on one page") },
                    leadingIcon = { RadioButton(n == perPage, null) },
                    onClick = {
                        set(n)
                        open = false
                    },
                )
        }
    }
}
