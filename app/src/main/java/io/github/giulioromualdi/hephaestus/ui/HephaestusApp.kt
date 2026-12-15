package io.github.giulioromualdi.hephaestus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.Dest
import io.github.giulioromualdi.hephaestus.HephaestusViewModel
import io.github.giulioromualdi.hephaestus.R

@Composable
fun HephaestusApp(model: HephaestusViewModel) {
    val remembered = remember { mutableSetOf<String>() }
    HephaestusTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(horizontal = 14.dp)
            ) {
                BackHandler(model.canGoBack && model.dest != Dest.Projects) { model.back() }
                TopBar(model)
                val session = model.session
                // Keeps tabs and scroll positions of screens below the top one, so Back restores them.
                val saved = rememberSaveableStateHolder()
                val keys = model.stack.map { it.toString() }
                LaunchedEffect(keys) {
                    // Forget screens that were popped off the back stack.
                    remembered.filterNot { it in keys }.forEach(saved::removeState)
                    remembered.retainAll(keys.toSet())
                    remembered.addAll(keys)
                }
                val d = model.dest
                saved.SaveableStateProvider(d.toString()) {
                    when (d) {
                        Dest.Login -> LoginScreen(model)
                        Dest.Projects -> ProjectsScreen(model)
                        Dest.About -> AboutScreen()
                        is Dest.ProjectHome -> if (session != null) key(session) { ProjectScreen(model, session) }
                        is Dest.RunPage -> if (session != null) key(session, d.runId) { RunScreen(model, session, d.runId) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(m: HephaestusViewModel) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val d = m.dest
    val session = m.session
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (m.canGoBack && d != Dest.Projects)
            IconButton(onClick = m::back, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        else {
            Image(painterResource(R.drawable.ic_hephaestus_logo), null, Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
        }
        // Project and run pages put their title here instead of in a header of their own.
        Column(Modifier.weight(1f).offset(x = if (m.canGoBack && d != Dest.Projects) (-8).dp else 0.dp)) {
            when {
                d is Dest.ProjectHome -> TitleLines(d.project.name, d.project.entity + (d.project.runCount?.let { " · $it runs" } ?: ""))
                d is Dest.RunPage && session != null -> {
                    val run = session.run(d.runId) ?: session.details[d.runId]?.value?.run
                    TitleLines(run?.name ?: d.runId, listOfNotNull(run?.state, run?.runtimeSeconds?.let(::formatDuration), d.project.name).joinToString(" · "))
                }
                d == Dest.Projects -> TitleLines("Hephaestus", if (m.demo) "Demo mode · synthetic data" else m.account?.username?.let { "Signed in as $it" }.orEmpty())
                else -> TitleLines("Hephaestus", "")
            }
        }
        if (d is Dest.ProjectHome) FavoriteButton(m.isFavorite(d.project), d.project.name) { m.toggleFavorite(d.project) }
        val link =
            m.site?.let { site ->
                when (d) {
                    is Dest.ProjectHome -> site.workspace(d.project)
                    is Dest.RunPage -> site.run(d.project, d.runId)
                    else -> null
                }
            }
        if (link != null) IconButton(onClick = { shareText(ctx, link.toString()) }) { Icon(Icons.Default.Share, "Share link") }
        if (d == Dest.Login) IconButton(onClick = m::openAbout) { Icon(Icons.Default.Info, "About") }
        if (d != Dest.Login && d != Dest.About)
            Box {
                IconButton(onClick = { menu = true }, Modifier.offset(x = 12.dp)) { Icon(Icons.Default.MoreVert, "Menu") }
                DropdownMenu(menu, { menu = false }) {
                    m.site?.let { site ->
                        DropdownMenuItem(text = { Text(if (link == null) "Open W&B in browser" else "Open this page in W&B") }, onClick = {
                            menu = false
                            openWeb(ctx, link ?: site.web)
                        })
                    }
                    DropdownMenuItem(text = { Text("About Hephaestus") }, onClick = {
                        menu = false
                        m.openAbout()
                    })
                    DropdownMenuItem(text = { Text(if (m.demo) "Leave demo" else "Sign out") }, onClick = {
                        menu = false
                        m.disconnect()
                    })
                }
            }
    }
}

@Composable
private fun TitleLines(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (subtitle.isNotBlank()) Muted(subtitle, maxLines = 1)
}
