package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.HephaestusViewModel
import io.github.giulioromualdi.hephaestus.MAX_VISIBLE_RUNS
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.Run
import io.github.giulioromualdi.hephaestus.data.RunOrder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox

private val STATES = listOf("running", "finished", "crashed", "failed", "killed")

@Composable
internal fun ProjectScreen(m: HephaestusViewModel, session: ProjectSession) {
    val p = session.project
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        SwipeTabs(listOf("Workspace", "Runs", "Compare"), pager = pager) { tab ->
            when (tab) {
                0 ->
                    Workspace(session, session.visible.toList(), m.settings, m::updateSettings, scope = "project", pinned = m.pinned(p), togglePin = { m.togglePin(p, it) }, pageSizes = m.pageSizes(p), setPageSize = { s, n -> m.setPageSize(p, s, n) }) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "visible-runs") { VisibleRunsBar(session) { scope.launch { pager.animateScrollToPage(1) } } }
                    }
                1 -> RunsTab(m, session)
                else -> CompareTab(session)
            }
        }
    }
}

@Composable
private fun VisibleRunsBar(session: ProjectSession, select: () -> Unit) {
    val runs = session.visibleRuns
    val labels = rememberRunLabels(runs.map { it.id }) { id -> session.run(id)?.name ?: id }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = select, label = { Text("Choose runs") }, leadingIcon = { Pill("${runs.size}") })
        for (run in runs) {
            FilterChip(
                selected = true,
                onClick = { session.toggle(run.id) },
                label = { Text(labels[run.id] ?: run.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) },
                leadingIcon = { Dot(runColor(session.color(run.id)), 10) },
                modifier = Modifier.semantics { contentDescription = "Hide ${run.name}" },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunsTab(m: HephaestusViewModel, session: ProjectSession) {
    val q = session.query
    var search by rememberSaveable(session.project.key) { mutableStateOf(q.search) }
    var more by remember { mutableStateOf(false) }
    var sortMetric by remember { mutableStateOf(false) }
    LaunchedEffect(search) {
        if (search == session.query.search) return@LaunchedEffect
        delay(400)
        session.updateQuery(session.query.copy(search = search))
    }
    val numeric = session.visible.flatMap { session.keys[it]?.value?.numeric.orEmpty() }.distinct().sorted()
    LaunchedEffect(Unit) { session.ensureKeys(session.visible.toList()) }
    if (more) MoreFilters(session) { more = false }
    if (sortMetric)
        KeyPicker("Sort by summary metric", numeric, close = { sortMetric = false }) {
            session.updateQuery(session.query.copy(sortMetric = it))
            sortMetric = false
        }
    val page = session.runs
    SearchField(search, { search = it }, "Search run names (regex)")
    PullToRefreshBox(page.busy && page.rows.isNotEmpty(), { session.loadRuns() }, Modifier.fillMaxSize()) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        item(key = "filters") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SortMenu(session) { sortMetric = true }
                if (q.active)
                    AssistChip(onClick = {
                        search = ""
                        session.updateQuery(q.copy(search = "", states = emptySet(), tags = emptySet(), group = "", user = ""))
                    }, label = { Text("Clear filters") })
                for (state in STATES) {
                    FilterChip(
                        state in q.states,
                        { session.updateQuery(q.copy(states = if (state in q.states) q.states - state else q.states + state)) },
                        label = { Text(state) },
                        leadingIcon = { Dot(stateColor(state), 8) },
                    )
                }
                m.account?.username?.let { me ->
                    FilterChip(q.user == me, { session.updateQuery(q.copy(user = if (q.user == me) "" else me)) }, label = { Text("Mine") })
                }
                AssistChip(onClick = { more = true }, label = { Text(if (q.tags.isNotEmpty() || q.group.isNotBlank()) "Tags & group •" else "Tags & group") })
            }
        }
        item(key = "counts") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("${page.rows.size} loaded · ${session.visible.size}/$MAX_VISIBLE_RUNS on charts", Modifier.weight(1f), maxLines = 1)
                TextButton(onClick = { session.showOnly(page.rows.take(5).map { it.id }) }, enabled = page.rows.isNotEmpty()) { Text("Top 5") }
                TextButton(onClick = { session.showOnly(emptyList()) }, enabled = session.visible.isNotEmpty()) { Text("Hide all") }
            }
        }
        val labels = shortLabels(page.rows.map { it.name }).map { it.removePrefix("…") }
        itemsIndexed(page.rows, key = { _, run -> run.id }) { i, run -> RunRow(m, session, run, labels[i]) }
        item { PageFooter(page, page.rows.isEmpty(), "No runs match these filters. Try clearing some of them.", "🔍") { session.loadRuns(it) } }
    }
    }
}

@Composable
private fun SortMenu(session: ProjectSession, pickMetric: () -> Unit) {
    val q = session.query
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(if (q.sortMetric.isNotBlank()) "Sort: ${q.sortMetric} ${if (q.ascending) "↑" else "↓"}" else "Sort: ${q.order.label}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp)) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        DropdownMenu(open, { open = false }) {
            for (order in RunOrder.entries)
                DropdownMenuItem(text = { Text(order.label) }, onClick = {
                    session.updateQuery(q.copy(order = order, sortMetric = ""))
                    open = false
                })
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Summary metric…") }, onClick = {
                open = false
                pickMetric()
            })
            if (q.sortMetric.isNotBlank())
                DropdownMenuItem(text = { Text(if (q.ascending) "Descending" else "Ascending") }, onClick = {
                    session.updateQuery(q.copy(ascending = !q.ascending))
                    open = false
                })
        }
    }
}

@Composable
private fun MoreFilters(session: ProjectSession, close: () -> Unit) {
    val q = session.query
    var tags by remember { mutableStateOf(q.tags.joinToString(", ")) }
    var group by remember { mutableStateOf(q.group) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Filter runs") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(tags, { tags = it }, label = { Text("Any of these tags (comma separated)") }, singleLine = true)
                OutlinedTextField(group, { group = it }, label = { Text("Group (exact name)") }, singleLine = true)
                val groups = session.runs.rows.map { it.group }.filter(String::isNotBlank).distinct()
                if (groups.isNotEmpty()) {
                    Muted("Groups in loaded runs")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g -> SuggestionChip(onClick = { group = g }, label = { Text(g) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                session.updateQuery(q.copy(tags = tags.split(',').map(String::trim).filter(String::isNotEmpty).toSet(), group = group.trim()))
                close()
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun RunRow(m: HephaestusViewModel, session: ProjectSession, run: Run, label: String) {
    val shown = run.id in session.visible
    val color = runColor(session.color(run.id))
    val metric = session.query.sortMetric
    SoftCard(onClick = { m.openRun(session.project, run.id) }) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clickable { session.toggle(run.id) }.semantics { contentDescription = (if (shown) "Hide " else "Show ") + run.name },
                contentAlignment = Alignment.Center,
            ) {
                Dot(color, 16, filled = shown)
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    StateBadge(run.state)
                }
                if (run.notes.isNotBlank()) Text(run.notes, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Muted(
                    listOfNotNull(
                        run.user.takeIf { it.isNotBlank() },
                        relativeTime(run.createdAt),
                        run.runtimeSeconds?.let { "⏱ " + formatDuration(it) },
                        run.group.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    maxLines = 1,
                )
                if (run.tags.isNotEmpty()) Muted(run.tags.joinToString(" ") { "#$it" }, maxLines = 1)
            }
            if (metric.isNotBlank()) Text(run.summary[metric]?.let(::formatValue) ?: "—", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun CompareTab(session: ProjectSession) {
    val runs = session.visible.toList()
    LaunchedEffect(runs, session.revision) { runs.forEach { session.ensureDetail(it) } }
    var summary by rememberSaveable { mutableStateOf(false) }
    var onlyDiff by rememberSaveable { mutableStateOf(true) }
    var search by rememberSaveable { mutableStateOf("") }
    val details = runs.map { session.details[it] }
    val maps = details.map { d -> d?.value?.let { if (summary) it.summary else it.config } }
    val matcher = remember(search) { panelFilter(search) }
    val keys =
        remember(maps, onlyDiff, search) {
            maps.filterNotNull().flatMap { it.keys }.distinct().sorted().filter(matcher).filter { k ->
                !onlyDiff || maps.size < 2 || maps.map { it?.get(k) }.distinct().size > 1
            }
        }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(!summary, { summary = false }, label = { Text("Config") })
        FilterChip(summary, { summary = true }, label = { Text("Summary") })
        Spacer(Modifier.weight(1f))
        Text("Only differences", style = MaterialTheme.typography.labelMedium)
        Switch(onlyDiff, { onlyDiff = it })
    }
    SearchField(search, { search = it }, "Search keys (regex)")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        item {
            if (runs.isEmpty()) EmptyState("⚖️", "Nothing to compare yet", "Choose runs in the Runs tab and their config and summary appear here side by side.")
            if (details.any { it == null || it.busy }) LinearProgressIndicator(Modifier.fillMaxWidth())
            details.firstNotNullOfOrNull { it?.error }?.let { ErrorLine(it) }
            Muted("${keys.size} keys")
        }
        items(keys, key = { it }) { k ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(k, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                runs.forEachIndexed { i, id ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 5.dp)) { Dot(runColor(session.color(id)), 8) }
                        Spacer(Modifier.width(6.dp))
                        SelectionContainer { Text(maps[i]?.get(k) ?: "—", style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp))
            }
        }
    }
}
