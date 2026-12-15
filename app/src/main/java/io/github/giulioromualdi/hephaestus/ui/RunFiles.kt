package io.github.giulioromualdi.hephaestus.ui

import android.app.DownloadManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import io.github.giulioromualdi.hephaestus.Listing
import io.github.giulioromualdi.hephaestus.ProjectSession
import io.github.giulioromualdi.hephaestus.data.Artifact
import io.github.giulioromualdi.hephaestus.data.RunFile
import io.github.giulioromualdi.hephaestus.messageFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun Files(session: ProjectSession, runId: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var listing by remember(runId) { mutableStateOf(Listing<RunFile>()) }
    var folder by rememberSaveable(runId) { mutableStateOf("") }
    var open by remember { mutableStateOf<RunFile?>(null) }
    fun load(more: Boolean) {
        val current = listing
        if (current.busy || (more && current.next == null)) return
        listing = current.copy(busy = true, error = null)
        scope.launch {
            try {
                val page = session.files(runId, if (more) current.next else null)
                listing = Listing((if (more) current.rows + page.rows else page.rows).distinctBy { it.name }, page.next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listing = current.copy(busy = false, error = messageFor(e), failedMore = more)
            }
        }
    }
    LaunchedEffect(runId) { load(false) }
    open?.let { FileDialog(session, runId, it) { open = null } }
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    val inFolder = listing.rows.filter { it.name.startsWith(prefix) }
    val subfolders = inFolder.map { it.name.removePrefix(prefix) }.filter { '/' in it }.map { it.substringBefore('/') }.distinct().sorted()
    val here = inFolder.filter { '/' !in it.name.removePrefix(prefix) }.sortedBy { it.name }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("/" + folder, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                if (folder.isNotEmpty()) TextButton(onClick = { folder = folder.substringBeforeLast('/', "") }) { Text("Up") }
            }
            if (listing.next != null) Muted("Folders fill in as more pages load.")
        }
        items(subfolders, key = { "dir/$it" }) { name ->
            ListItem(
                headlineContent = { Text("$name/") },
                supportingContent = { Muted("${inFolder.count { it.name.startsWith("$prefix$name/") }} files") },
                modifier = Modifier.clickable { folder = prefix + name },
            )
        }
        items(here, key = { "file/${it.name}" }) { f ->
            ListItem(
                headlineContent = { Text(f.name.removePrefix(prefix), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Muted(listOfNotNull(f.bytes?.let(::formatBytes), f.mime.substringBefore(';').takeIf { it.isNotBlank() }, f.updatedAt.takeIf { it.isNotBlank() }?.let(::relativeTime)).joinToString(" · "))
                },
                modifier = Modifier.clickable { open = f },
            )
        }
        item { PageFooter(listing, listing.rows.isEmpty(), "This run has no files.", "📁") { load(it) } }
    }
}

@Composable
private fun FileDialog(session: ProjectSession, runId: String, file: RunFile, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kind = previewOf(file.name, mime = file.mime)
    val previewable = kind != Preview.OTHER && (kind != Preview.TEXT || (file.bytes ?: 0) <= 5_000_000)
    var show by remember { mutableStateOf(previewable && (file.bytes ?: 0) <= 20_000_000) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close) { Text("Close") }
                }
                Muted(listOfNotNull(file.bytes?.let(::formatBytes), file.mime.takeIf { it.isNotBlank() }).joinToString(" · "))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            val url = runCatching { session.fileUrl(runId, file.name) }.getOrNull()
                            if (url == null) Toast.makeText(ctx, "Download not available.", Toast.LENGTH_LONG).show()
                            else download(ctx, url, file.name)
                        }
                    }) { Text("Download") }
                    if (previewable && !show) Button(onClick = { show = true }) { Text("Preview") }
                }
                if (show) RemoteFile(session, runId, file.name, kind, compact = false)
            }
        }
    }
}

/** Saves to Downloads/Hephaestus via the system download manager, or hands over to the browser. */
private fun download(context: Context, url: String, name: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return openWeb(context, url)
    val manager = context.getSystemService(DownloadManager::class.java)
    val file = name.replace('/', '_')
    manager.enqueue(
        DownloadManager.Request(url.toUri())
            .setTitle(file)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Hephaestus/$file")
    )
    Toast.makeText(context, "Downloading to Downloads/Hephaestus", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun Artifacts(session: ProjectSession, runId: String) {
    var items by remember(runId) { mutableStateOf<List<Artifact>?>(null) }
    var error by remember(runId) { mutableStateOf<String?>(null) }
    LaunchedEffect(runId, session.revision) {
        try {
            items = session.artifacts(runId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = messageFor(e)
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            if (items == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorLine(it) }
            if (items?.isEmpty() == true) EmptyState("📦", "No artifacts", "This run neither logged nor used artifacts.")
        }
        for ((output, title) in listOf(true to "Logged by this run", false to "Used by this run")) {
            val list = items.orEmpty().filter { it.output == output }
            if (list.isEmpty()) continue
            item(key = title) { SectionTitle(title) }
            items(list, key = { "$output/${it.name}:${it.version}" }) { a ->
                ListItem(
                    headlineContent = { Text("${a.name}:${a.version}") },
                    supportingContent = {
                        Muted(listOfNotNull(a.type, a.size?.let(::formatBytes), a.aliases.takeIf { it.isNotEmpty() }?.joinToString(", "), a.createdAt.takeIf { it.isNotBlank() }?.let(::relativeTime)).joinToString(" · "))
                    },
                )
            }
        }
    }
}
