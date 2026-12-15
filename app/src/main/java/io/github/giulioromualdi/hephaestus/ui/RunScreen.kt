package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.giulioromualdi.hephaestus.HephaestusViewModel
import io.github.giulioromualdi.hephaestus.ProjectSession

@Composable
internal fun RunScreen(m: HephaestusViewModel, session: ProjectSession, runId: String) {
    val p = session.project
    Column(Modifier.fillMaxSize()) {
        SwipeTabs(listOf("Overview", "Charts", "Logs", "Files", "Artifacts"), scrollable = true) { tab ->
            when (tab) {
                0 -> Overview(session, runId)
                1 -> Workspace(session, listOf(runId), m.settings, m::updateSettings, scope = "run:$runId", pinned = m.pinned(p), togglePin = { m.togglePin(p, it) }, pageSizes = m.pageSizes(p), setPageSize = { s, n -> m.setPageSize(p, s, n) })
                2 -> Logs(session, runId)
                3 -> Files(session, runId)
                else -> Artifacts(session, runId)
            }
        }
    }
}
