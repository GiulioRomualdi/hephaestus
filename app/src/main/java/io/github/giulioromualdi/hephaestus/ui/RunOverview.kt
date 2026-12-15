package io.github.giulioromualdi.hephaestus.ui

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.Detail

@Composable
internal fun Overview(session: ProjectSession, runId: String) {
    val state = session.details[runId]
    LaunchedEffect(runId, session.revision) { session.ensureDetail(runId) }
    var search by rememberSaveable(runId) { mutableStateOf("") }
    val detail = state?.value
    if (detail != null) SearchField(search, { search = it }, "Search config and summary (regex)")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        item(key = "status") {
            if (state == null || state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state?.error?.let { ErrorLine(it) }
        }
        if (detail != null) {
            item(key = "actions") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shown = runId in session.visible
                    OutlinedButton(onClick = { session.toggle(runId) }) { Text(if (shown) "Hide in workspace" else "Show in workspace") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { session.refresh(listOf(runId)) }) { Text("Refresh") }
                }
            }
            // While searching, the overview cards step aside so matches show up right away.
            if (search.isBlank()) item(key = "overview") { OverviewFields(detail) }
            item(key = "config-title") { SectionTitle("Config") }
            fieldItems(detail.config, search, "config")
            item(key = "summary-title") { SectionTitle("Summary") }
            fieldItems(detail.summary.filterKeys { !it.startsWith("_") || it in setOf("_step", "_runtime") }, search, "summary")
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.fieldItems(map: Map<String, String>, search: String, scope: String) {
    val match = panelFilter(search)
    val rows = map.entries.filter { match(it.key) }
    if (rows.isEmpty()) item(key = "$scope-empty") { Muted(if (map.isEmpty()) "Nothing recorded." else "No matching keys.") }
    items(rows, key = { "$scope/${it.key}" }) { (k, v) ->
        var expanded by rememberSaveable { mutableStateOf(false) }
        val long = v.length > 160 || v.count { it == '\n' } > 3
        Column(Modifier.fillMaxWidth().clickable(enabled = long) { expanded = !expanded }.padding(vertical = 3.dp)) {
            Text(k, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            SelectionContainer {
                Text(
                    v.toDoubleOrNull()?.let(::formatValue)?.takeIf { v.length > 12 }?.let { "$it  ($v)" } ?: v,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (long && !expanded) 3 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun OverviewFields(d: Detail) {
    val ctx = LocalContext.current
    val r = d.run
    val info = d.info
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (r.notes.isNotBlank())
            Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text("📝  " + r.notes, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
        val tiles =
            listOfNotNull(
                r.runtimeSeconds?.let { Triple("⏱", "Runtime", formatDuration(it)) },
                r.heartbeatAt.takeIf { it.isNotBlank() }?.let { Triple("💓", "Last update", relativeTime(it)) },
                Triple("📈", "History rows", formatValue(info.historyLineCount.toDouble())),
                Triple("📁", "Files", info.fileCount.toString()),
            )
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (emoji, label, value) -> StatTile(emoji, label, value, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        InfoCard(
            "Details",
            listOfNotNull(
                "Created" to "${r.createdAt.take(16).replace('T', ' ')} UTC · ${relativeTime(r.createdAt)}",
                r.user.takeIf { it.isNotBlank() }?.let { "Author" to it },
                r.group.takeIf { it.isNotBlank() }?.let { "Group" to it },
                r.jobType.takeIf { it.isNotBlank() }?.let { "Job type" to it },
                r.sweep.takeIf { it.isNotBlank() }?.let { "Sweep" to it },
                r.tags.takeIf { it.isNotEmpty() }?.let { "Tags" to it.joinToString(" ") { t -> "#$t" } },
                "Logged" to "${d.keys.numeric.size} metrics · ${d.keys.media.size} media keys",
            ),
        )
        InfoCard(
            "Environment",
            listOfNotNull(
                info.host.takeIf { it.isNotBlank() }?.let { "Host" to it },
                info.gpu.takeIf { it.isNotBlank() }?.let { "GPU" to (if (info.gpuCount > 1) "${info.gpuCount} × " else "") + it },
                info.python.takeIf { it.isNotBlank() }?.let { "Python" to it },
                info.os.takeIf { it.isNotBlank() }?.let { "OS" to it },
            ),
        )
        if (info.program.isNotBlank() || info.gitCommit.isNotBlank())
            SoftCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Code", style = MaterialTheme.typography.titleSmall)
                    if (info.program.isNotBlank())
                        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                            SelectionContainer {
                                Text((listOf("python", info.program) + info.args).joinToString(" "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    if (info.gitCommit.isNotBlank()) {
                        val web = githubCommit(info.gitRemote, info.gitCommit)
                        Text(
                            "🔗  " + listOf(info.gitRemote.removePrefix("https://").removeSuffix(".git"), info.gitCommit.take(10)).filter(String::isNotBlank).joinToString(" @ "),
                            Modifier.clickable(enabled = web != null) { web?.let { openWeb(ctx, it) } },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (web != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
    }
}

@Composable
private fun StatTile(emoji: String, label: String, value: String, modifier: Modifier) {
    SoftCard(modifier) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(label, maxLines = 1)
            }
        }
    }
}

/** A titled card of label/value rows; labels sit in a narrow left column to keep rows on one line. */
@Composable
private fun InfoCard(title: String, rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    SoftCard {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            rows.forEach { (k, v) ->
                Row {
                    Muted(k, Modifier.width(88.dp).padding(top = 2.dp))
                    SelectionContainer { Text(v, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

/** Web URL of a commit for GitHub, GitLab or Bitbucket remotes (HTTPS or SSH form). */
internal fun githubCommit(remote: String, commit: String): String? {
    if (remote.isBlank() || commit.isBlank()) return null
    val https =
        remote.trim().removeSuffix(".git").let {
            when {
                it.startsWith("git@") -> "https://" + it.removePrefix("git@").replaceFirst(':', '/')
                it.startsWith("ssh://git@") -> "https://" + it.removePrefix("ssh://git@")
                else -> it
            }
        }
    if (!https.startsWith("https://")) return null
    return when {
        "github.com" in https || "gitlab" in https -> "$https/commit/$commit"
        "bitbucket.org" in https -> "$https/commits/$commit"
        else -> null
    }
}
