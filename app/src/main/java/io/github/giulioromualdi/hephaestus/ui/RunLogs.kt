package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.messageFor
import kotlinx.coroutines.CancellationException

@Composable
internal fun Logs(session: ProjectSession, runId: String) {
    var count by rememberSaveable(runId) { mutableIntStateOf(500) }
    var lines by remember(runId) { mutableStateOf<List<String>?>(null) }
    var error by remember(runId) { mutableStateOf<String?>(null) }
    var busy by remember(runId) { mutableStateOf(false) }
    var search by rememberSaveable(runId) { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(runId, count, reload, session.revision) {
        busy = true
        error = null
        try {
            var result = session.logs(runId, count).map(::stripAnsi)
            if (result.isEmpty()) {
                val url = session.fileUrl(runId, "output.log")
                if (url != null) result = session.text(url, 2_000_000).lines().takeLast(count).map(::stripAnsi)
            }
            lines = result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = messageFor(e)
        } finally {
            busy = false
        }
    }
    val match = remember(search) { panelFilter(search) }
    val shown = lines.orEmpty().filter(match)
    val listState = rememberLazyListState()
    LaunchedEffect(lines) { if (shown.isNotEmpty() && search.isBlank()) listState.scrollToItem(shown.size + 1) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SearchField(search, { search = it }, "Filter lines (regex)", Modifier.weight(1f))
        IconButton(onClick = { reload++ }, enabled = !busy) { Icon(Icons.Default.Refresh, "Refresh") }
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("Last ${lines?.size ?: 0} lines", Modifier.weight(1f))
                if ((lines?.size ?: 0) >= count && count < 20_000) TextButton(onClick = { count *= 4 }) { Text("Load earlier") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorLine(it) }
            if (lines?.isEmpty() == true) EmptyState("📜", "No console output", "This run did not capture any logs.")
        }
        items(shown.size) { i ->
            Text(shown[i], fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, softWrap = true)
        }
        item { Spacer(Modifier.height(1.dp)) }
    }
}
