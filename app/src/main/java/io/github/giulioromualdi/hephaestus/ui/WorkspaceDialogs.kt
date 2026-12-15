package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.AxisKind
import io.github.giulioromualdi.hephaestus.data.ChartSettings
import io.github.giulioromualdi.hephaestus.data.XAxis

@Composable
internal fun FullscreenPanel(
    session: ProjectSession,
    runIds: List<String>,
    settings: ChartSettings,
    panel: Panel,
    numeric: List<String>,
    close: () -> Unit,
) {
    var smoothing by remember { mutableFloatStateOf(settings.smoothing) }
    var logY by remember { mutableStateOf(settings.logY) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(14.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(panel.key, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close) { Text("Close") }
                }
                Muted("Pinch sideways to zoom steps, vertically to zoom values. Two fingers pan, one finger inspects, double tap resets.")
                Spacer(Modifier.height(8.dp))
                PanelChart(session, runIds, settings, panel, 360.dp, zoomable = true, legendLimit = 50, smoothing = smoothing, logY = logY)
                Spacer(Modifier.height(10.dp))
                Text("Smoothing ${"%.2f".format(smoothing)}", style = MaterialTheme.typography.labelLarge)
                Slider(smoothing, { smoothing = it }, valueRange = 0f..0.99f)
                ToggleRow("Logarithmic y axis", logY) { logY = it }
                if (panel is Panel.Line && panel.key !in numeric) Muted("This key is not logged by the visible runs.")
            }
        }
    }
}

@Composable
internal fun SettingsDialog(settings: ChartSettings, numeric: List<String>, apply: (ChartSettings) -> Unit, close: () -> Unit) {
    var draft by remember { mutableStateOf(settings) }
    var pickMetric by remember { mutableStateOf(false) }
    if (pickMetric)
        KeyPicker("X axis metric", numeric, close = { pickMetric = false }) {
            draft = draft.copy(xAxis = XAxis(it))
            pickMetric = false
        }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Workspace settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("X axis", style = MaterialTheme.typography.labelLarge)
                for (axis in listOf(XAxis.STEP, XAxis.RUNTIME, XAxis.TIMESTAMP)) {
                    Row(Modifier.fillMaxWidth().clickable { draft = draft.copy(xAxis = axis) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(draft.xAxis == axis, { draft = draft.copy(xAxis = axis) })
                        Text(axis.label)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { pickMetric = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(draft.xAxis.kind == AxisKind.METRIC, { pickMetric = true })
                    Text(if (draft.xAxis.kind == AxisKind.METRIC) "Metric: ${draft.xAxis.key}" else "Custom metric…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Smoothing (EMA) ${"%.2f".format(draft.smoothing)}", style = MaterialTheme.typography.labelLarge)
                Slider(draft.smoothing, { draft = draft.copy(smoothing = it) }, valueRange = 0f..0.99f)
                ToggleRow("Show original line when smoothing", draft.showRaw) { draft = draft.copy(showRaw = it) }
                ToggleRow("Logarithmic y axis", draft.logY) { draft = draft.copy(logY = it) }
                Text("Points per line", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in listOf(250, 500, 1000, 2000))
                        FilterChip(draft.samples == n, { draft = draft.copy(samples = n) }, label = { Text("$n") })
                }
                Text("Columns", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in 0..3)
                        FilterChip(draft.columns == n, { draft = draft.copy(columns = n) }, label = { Text(if (n == 0) "Auto" else "$n") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                apply(draft)
                close()
            }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = { draft = ChartSettings() }) { Text("Defaults") }
        },
    )
}

/** Searchable key list; free text is accepted for keys not in [keys]. */
@Composable
internal fun KeyPicker(title: String, keys: List<String>, close: () -> Unit, select: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val matches = remember(keys, text) { keys.filter(panelFilter(text)) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("Search or type a key") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(matches, key = { it }) { key ->
                        Text(
                            key,
                            Modifier.fillMaxWidth().clickable { select(key) }.padding(vertical = 10.dp),
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { select(text.trim()) }, enabled = text.isNotBlank()) { Text("Use key") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}
