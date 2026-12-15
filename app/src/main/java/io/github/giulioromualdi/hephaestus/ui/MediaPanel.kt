package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.SubcomposeAsyncImage
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.MediaFile
import io.github.giulioromualdi.hephaestus.messageFor
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

private const val TEXT_LIMIT = 1_000_000

internal enum class Preview {
    IMAGE,
    VIDEO,
    TABLE,
    TEXT,
    OTHER,
}

private val textExtensions =
    setOf("txt", "log", "json", "yaml", "yml", "py", "diff", "patch", "md", "csv", "tsv", "toml", "cfg", "ini", "sh", "xml", "html", "js", "ts", "kt", "cpp", "h", "c", "rs", "go", "jsonl")

internal fun previewOf(path: String, type: String = "", mime: String = ""): Preview {
    val ext = path.substringAfterLast('.', "").lowercase()
    return when {
        type == "table-file" || path.endsWith(".table.json") -> Preview.TABLE
        ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp") || mime.startsWith("image/") -> Preview.IMAGE
        ext in setOf("mp4", "webm", "mkv", "mov", "m4v") || mime.startsWith("video/") -> Preview.VIDEO
        type.startsWith("image") -> Preview.IMAGE
        ext in textExtensions || mime.startsWith("text/") || mime.contains("json") || mime.contains("yaml") -> Preview.TEXT
        else -> Preview.OTHER
    }
}

/** Media logged under [key] by each run, at the step chosen with a shared slider. */
@Composable
internal fun MediaPanel(session: ProjectSession, runIds: List<String>, key: String, type: String) {
    val owners = runIds.filter { session.keys[it]?.value?.media?.containsKey(key) == true }
    val labels = rememberRunLabels(owners) { id -> session.run(id)?.name ?: id }
    LaunchedEffect(owners, session.revision) { owners.forEach { session.ensureMedia(it, key) } }
    val states = owners.map { session.media["$it|$key"] }
    val steps = remember(states) { states.flatMap { s -> s?.value.orEmpty().map { it.step } }.distinct().sorted() }
    var index by remember(key) { mutableStateOf<Int?>(null) }
    val position = (index ?: steps.lastIndex).coerceIn(0, (steps.size - 1).coerceAtLeast(0))
    val step = steps.getOrNull(position)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (states.any { it == null || it.busy }) LinearProgressIndicator(Modifier.fillMaxWidth())
        states.firstNotNullOfOrNull { it?.error }?.let { ErrorLine(it) }
        if (steps.isEmpty()) {
            if (states.none { it == null || it.busy }) Muted("No $type entries found.")
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Step $step", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Muted("${position + 1} / ${steps.size}")
        }
        if (steps.size > 1)
            Slider(
                position.toFloat(),
                { index = it.toInt().coerceIn(0, steps.lastIndex) },
                valueRange = 0f..steps.lastIndex.toFloat(),
                steps = (steps.size - 2).coerceIn(0, 200),
            )
        // One tile per run; several runs scroll sideways like panels in the W&B media grid.
        @Composable
        fun tile(runId: String, modifier: Modifier) {
            val entries = session.media["$runId|$key"]?.value.orEmpty()
            val entry = entries.lastOrNull { step != null && it.step <= step } ?: entries.firstOrNull() ?: return
            Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(runColor(session.color(runId)), 8)
                    Spacer(Modifier.width(6.dp))
                    Text(labels[runId] ?: runId, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.step != step) Muted("step ${entry.step}")
                }
                for (file in entry.files.take(4)) MediaFileView(session, runId, file)
                if (entry.files.size > 4) Muted("+${entry.files.size - 4} more files at this step")
            }
        }
        if (owners.size == 1) tile(owners.single(), Modifier.fillMaxWidth())
        else
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (runId in owners) tile(runId, Modifier.width(250.dp))
            }
    }
}

@Composable
private fun MediaFileView(session: ProjectSession, runId: String, file: MediaFile) {
    key(runId, file.path) {
        if (file.caption.isNotBlank()) Muted(file.caption)
        RemoteFile(session, runId, file.path, previewOf(file.path, file.type), compact = true)
    }
}

/** Resolves a signed URL for a run file and renders it according to [kind]. */
@Composable
internal fun RemoteFile(session: ProjectSession, runId: String, path: String, kind: Preview, compact: Boolean) {
    val context = LocalContext.current
    var url by remember(runId, path) { mutableStateOf<String?>(null) }
    var error by remember(runId, path) { mutableStateOf<String?>(null) }
    LaunchedEffect(runId, path) {
        try {
            url = session.fileUrl(runId, path) ?: run {
                error = "File not available."
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = messageFor(e)
        }
    }
    error?.let {
        Muted(it)
        return
    }
    val link = url ?: return LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
    when (kind) {
        Preview.IMAGE -> ZoomableImage(link, path)
        Preview.VIDEO -> VideoTile(link)
        Preview.TABLE -> TablePreview(session, link, compact)
        Preview.TEXT -> TextPreview(session, link, path)
        Preview.OTHER -> OutlinedButton(onClick = { openWeb(context, link) }) { Text("Open in browser") }
    }
}

@Composable
private fun ZoomableImage(url: String, description: String) {
    var full by remember { mutableStateOf(false) }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        loading = { Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } },
        error = { Muted("Could not load the image.") },
        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(6.dp)).clickable { full = true },
    )
    if (full)
        Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clickable { full = false }, contentAlignment = Alignment.Center) {
                SubcomposeAsyncImage(model = url, contentDescription = description, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
}

/** Starts streaming only when tapped, to save mobile data. */
@Composable
private fun VideoTile(url: String) {
    var playing by remember(url) { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    if (!playing) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).clickable { playing = true },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayArrow, "Play video", Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
        return
    }
    if (full)
        Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black), contentAlignment = Alignment.Center) {
                VideoPlayer(url, Modifier.fillMaxWidth())
                TextButton(onClick = { full = false }, Modifier.align(Alignment.TopEnd)) { Text("Close") }
            }
        }
    else {
        VideoPlayer(url, Modifier.fillMaxWidth())
        TextButton(onClick = { full = true }) { Text("Full screen") }
    }
}

@Composable
private fun VideoPlayer(url: String, modifier: Modifier) {
    val context = LocalContext.current
    var ratio by remember { mutableFloatStateOf(16 / 9f) }
    val player =
        remember(url) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(url))
                repeatMode = Player.REPEAT_MODE_ONE
                volume = 0f
                playWhenReady = true
                prepare()
            }
        }
    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0)
                        ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player } },
        modifier = modifier.aspectRatio(ratio.coerceIn(0.3f, 4f)).clip(RoundedCornerShape(6.dp)),
    )
}

internal data class Table(val columns: List<String>, val rows: List<List<String>>, val total: Int)

internal fun parseTable(text: String, limit: Int): Table {
    val root = JSONObject(text)
    val columns = root.optJSONArray("columns") ?: JSONArray()
    val data = root.optJSONArray("data") ?: JSONArray()
    fun cell(v: Any?): String =
        when (v) {
            null, JSONObject.NULL -> ""
            is JSONObject -> v.optString("_type").ifBlank { v.toString() }.let { if (v.has("path")) "[$it] ${v.optString("path").substringAfterLast('/')}" else it }
            else -> v.toString()
        }
    val rows =
        (0 until minOf(data.length(), limit)).map { i ->
            val row = data.optJSONArray(i) ?: JSONArray()
            (0 until row.length()).map { cell(row.opt(it)) }
        }
    return Table((0 until columns.length()).map { columns.get(it).toString() }, rows, data.length())
}

@Composable
private fun TablePreview(session: ProjectSession, url: String, compact: Boolean) {
    var table by remember(url) { mutableStateOf<Table?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        try {
            table = parseTable(session.text(url, 4 * TEXT_LIMIT), if (compact) 20 else 500)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (e is org.json.JSONException) "The table is too large or not valid JSON." else messageFor(e)
        }
    }
    error?.let { return ErrorLine(it) }
    val t = table ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        val cell = Modifier.width(130.dp).padding(4.dp)
        Row { t.columns.forEach { Text(it, cell, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
        HorizontalDivider(Modifier.width((130 * t.columns.size).dp))
        t.rows.forEach { r -> Row { r.forEach { Text(it, cell, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) } } }
    }
    if (t.total > t.rows.size) Muted("Showing ${t.rows.size} of ${t.total} rows.")
}

@Composable
private fun TextPreview(session: ProjectSession, url: String, path: String) {
    var text by remember(url) { mutableStateOf<String?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        try {
            val raw = session.text(url, TEXT_LIMIT)
            text = if (path.endsWith(".json")) runCatching { JSONObject(raw).toString(2) }.getOrDefault(raw) else raw
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = messageFor(e)
        }
    }
    error?.let { return ErrorLine(it) }
    val body = text ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    Box(Modifier.fillMaxWidth().heightIn(max = 560.dp).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(6.dp))) {
        SelectionContainer(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(8.dp)) {
            Text(stripAnsi(body).ifEmpty { "(empty file)" }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (body.length >= TEXT_LIMIT) Muted("Showing the first ${formatBytes(TEXT_LIMIT.toLong())}.")
}
