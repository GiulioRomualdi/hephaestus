package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import io.github.giulioromualdi.hephaestus.HephaestusViewModel
import io.github.giulioromualdi.hephaestus.data.Project

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectsScreen(m: HephaestusViewModel) {
    var search by rememberSaveable(m.entity) { mutableStateOf("") }
    var choose by remember { mutableStateOf(false) }
    var showLink by rememberSaveable { mutableStateOf(false) }
    val page = m.projects
    val match = remember(search) { panelFilter(search) }
    val visible = page.rows.filter { match(it.name) || match(it.description) }
    val favorites = m.favorites.filter { match(it.name) || match(it.description) }
    val recent = m.recent.filterNot(m::isFavorite).takeIf { search.isBlank() }.orEmpty()
    if (choose)
        EntityDialog(m.account?.entities.orEmpty(), { choose = false }) {
            m.changeEntity(it)
            choose = false
        }
    Column(Modifier.fillMaxSize()) {
        // The search stays outside the list: items above it change while typing, which would
        // recreate the field, drop its focus and close the keyboard.
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(search, { search = it }, "Search projects (regex)", Modifier.weight(1f))
            TextButton(onClick = { showLink = !showLink }) { Text(if (showLink) "Close" else "Paste link") }
        }
        if (showLink) LinkField(m)
        PullToRefreshBox(page.busy && page.rows.isNotEmpty(), { m.loadProjects() }, Modifier.fillMaxSize()) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "entities") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (e in m.account?.entities.orEmpty()) FilterChip(e == m.entity, { m.changeEntity(e) }, label = { Text(e) })
                    AssistChip(onClick = { choose = true }, label = { Text("Other…") })
                }
            }
            if (recent.isNotEmpty()) item(key = "recent") { RecentProjects(recent, m::clearRecent, m::openProject) }
            if (favorites.isNotEmpty()) {
                item(key = "fav-title") { SectionTitle("★ Favorites") }
                items(favorites, key = { "fav/" + it.key }) { p ->
                    val fresh = page.rows.firstOrNull { it.key == p.key } ?: p
                    ProjectCard(fresh, favorite = true, showEntity = true, star = { m.toggleFavorite(fresh) }) { m.openProject(fresh) }
                }
                if (visible.isNotEmpty()) item(key = "all-title") { SectionTitle("All projects in ${m.entity}") }
            }
            items(visible, key = { it.key }) { p -> ProjectCard(p, m.isFavorite(p), star = { m.toggleFavorite(p) }) { m.openProject(p) } }
            item(key = "footer") { PageFooter(page, visible.isEmpty(), "No projects found for ${m.entity}. Try another entity above.", "🗂️") { m.loadProjects(it) } }
        }
        }
    }
}

@Composable
private fun LinkField(m: HephaestusViewModel) {
    var link by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(link, { link = it }, Modifier.weight(1f), label = { Text("W&B project or run link") }, singleLine = true)
            TextButton(onClick = { if (m.openLink(link)) link = "" }, enabled = link.isNotBlank()) { Text("Open") }
        }
        m.linkError?.let { ErrorLine(it) }
    }
}

@Composable
private fun RecentProjects(recent: List<Project>, clear: () -> Unit, open: (Project) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Jump back in", Modifier.weight(1f))
            TextButton(onClick = clear) { Text("Clear") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in recent)
                SoftCard(Modifier.width(260.dp), onClick = { open(p) }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name, 32)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Muted(p.entity, maxLines = 1)
                        }
                    }
                }
        }
    }
}

@Composable
private fun ProjectCard(p: Project, favorite: Boolean, showEntity: Boolean = false, star: () -> Unit, open: () -> Unit) {
    SoftCard(onClick = open) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.name, 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (showEntity) Muted(p.entity, maxLines = 1)
                if (p.description.isNotBlank()) Muted(p.description, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    p.runCount?.let { Pill("$it runs") }
                    if (p.lastActive.isNotBlank()) Muted("active " + relativeTime(p.lastActive), maxLines = 1)
                    if (p.access.equals("PRIVATE", true)) Muted("· 🔒", maxLines = 1)
                }
            }
            FavoriteButton(favorite, p.name, star)
        }
    }
}

@Composable
private fun EntityDialog(entities: List<String>, close: () -> Unit, select: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Choose an entity") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(input, { input = it }, label = { Text("User or team name") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 230.dp)) {
                    items(entities.filter { it.contains(input, true) }) { value -> TextButton(onClick = { select(value) }) { Text(value) } }
                }
            }
        },
        confirmButton = { TextButton(onClick = { select(input.trim()) }, enabled = input.isNotBlank()) { Text("Open") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}
