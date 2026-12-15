package io.github.giulioromualdi.hephaestus

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.giulioromualdi.hephaestus.data.*
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Dest {
    data object Login : Dest

    data object Projects : Dest

    data class ProjectHome(val project: Project) : Dest

    data class RunPage(val project: Project, val runId: String) : Dest

    data object About : Dest
}

data class Listing<T>(
    val rows: List<T> = emptyList(),
    val next: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val failedMore: Boolean = false,
)

internal fun messageFor(e: Exception): String =
    when (e) {
        is ApiProblem -> e.message ?: "W&B error."
        is IOException -> "Connection failed. Check the network, VPN and API address."
        is IllegalArgumentException -> e.message ?: "Invalid configuration."
        is org.json.JSONException -> "Unexpected W&B response. Check server compatibility."
        else -> "Operation failed. Retry or sign in again."
    }

class HephaestusViewModel(app: Application) : AndroidViewModel(app) {
    private val vault = SessionVault(app)
    private val prefs = Prefs(app)

    val stack = mutableStateListOf<Dest>(Dest.Login)
    val dest: Dest
        get() = stack.last()

    var busy by mutableStateOf(true)
        private set

    var authError by mutableStateOf<String?>(null)
        private set

    var hasSavedSession by mutableStateOf(false)
        private set

    var account by mutableStateOf<Account?>(null)
        private set

    var site by mutableStateOf<Site?>(null)
        private set

    var repo by mutableStateOf<RunRepository?>(null)
        private set

    val demo: Boolean
        get() = repo is DemoRepository

    var entity by mutableStateOf("")
        private set

    var projects by mutableStateOf(Listing<Project>())
        private set

    var recent by mutableStateOf(prefs.recent())
        private set

    var favorites by mutableStateOf(prefs.favorites())
        private set

    fun isFavorite(p: Project) = favorites.any { it.key == p.key }

    private val pins = androidx.compose.runtime.mutableStateMapOf<String, Set<String>>()

    fun pinned(p: Project): Set<String> = pins.getOrPut(p.key) { prefs.pinned(p) }

    fun togglePin(p: Project, panel: String) {
        val now = pinned(p).let { if (panel in it) it - panel else it + panel }
        pins[p.key] = now
        prefs.setPinned(p, now)
    }

    private val pages = androidx.compose.runtime.mutableStateMapOf<String, Map<String, Int>>()

    /** Panels per page for each workspace section of [p]; 0 or absent shows them all. */
    fun pageSizes(p: Project): Map<String, Int> = pages.getOrPut(p.key) { prefs.pageSizes(p) }

    fun setPageSize(p: Project, section: String, size: Int) {
        val now = pageSizes(p).let { if (size > 0) it + (section to size) else it - section }
        pages[p.key] = now
        prefs.setPageSizes(p, now)
    }

    fun toggleFavorite(p: Project) {
        prefs.setFavorite(p, !isFavorite(p))
        favorites = prefs.favorites()
    }

    var settings by mutableStateOf(prefs.settings())
        private set

    var session by mutableStateOf<ProjectSession?>(null)
        private set

    var linkError by mutableStateOf<String?>(null)
        private set

    /** A link received before sign-in, opened once a session exists. */
    private var pendingLink: String? = null
    private var listJob: Job? = null

    init {
        busy = false
        resumeSaved()
    }

    /** Signs in with the session stored on this device; also used to retry after a network error. */
    fun resumeSaved() = authenticate {
        val saved =
            try {
                withContext(Dispatchers.IO) { vault.load() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                hasSavedSession = true
                throw e
            } ?: return@authenticate
        hasSavedSession = true
        start(GraphRepository(saved), saved.site)
    }

    fun connect(apiUrl: String, webUrl: String, key: String, remember: Boolean) = authenticate {
        val access = Access(Site.parse(apiUrl, webUrl), key.trim())
        require(access.apiKey.isNotEmpty()) { "Enter an API key." }
        val remote = GraphRepository(access)
        val viewer = remote.viewer()
        withContext(Dispatchers.IO) { if (remember) vault.save(access) else vault.clear() }
        hasSavedSession = remember
        enter(remote, access.site, viewer)
    }

    fun startDemo() = authenticate { start(DemoRepository(), null) }

    private fun authenticate(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        authError = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                authError = messageFor(e)
            } finally {
                busy = false
            }
        }
    }

    private suspend fun start(repository: RunRepository, base: Site?) = enter(repository, base, repository.viewer())

    private fun enter(repository: RunRepository, base: Site?, viewer: Account) {
        repo = repository
        site = base
        account = viewer
        stack.clear()
        stack += Dest.Projects
        val start =
            prefs.lastEntity.takeIf { it in viewer.entities }
                ?: recent.firstOrNull()?.entity?.takeIf { it in viewer.entities }
                ?: viewer.entities.firstOrNull().orEmpty()
        changeEntity(start)
        pendingLink?.let {
            pendingLink = null
            openLink(it)
        }
    }

    fun changeEntity(value: String) {
        listJob?.cancel()
        entity = value.trim()
        if (entity.isNotBlank()) prefs.lastEntity = entity
        projects = Listing()
        if (entity.isNotBlank()) loadProjects()
    }

    fun loadProjects(more: Boolean = false) {
        val source = repo ?: return
        if (entity.isBlank()) return
        val current = projects
        if (more && (current.busy || current.next == null)) return
        if (!more) listJob?.cancel()
        val owner = entity
        val cursor = if (more) current.next else null
        projects = current.copy(busy = true, error = null)
        listJob =
            viewModelScope.launch {
                try {
                    val page = source.projects(owner, cursor)
                    val rows = (if (more) current.rows + page.rows else page.rows).distinctBy { it.key }
                    projects = Listing(rows, page.next)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    projects = current.copy(busy = false, error = messageFor(e), failedMore = more)
                }
            }
    }

    private fun sessionFor(p: Project): ProjectSession {
        val current = session
        if (current != null && current.project.key == p.key) return current
        val source = checkNotNull(repo)
        return ProjectSession(p, source, viewModelScope).also {
            session = it
            it.loadRuns()
        }
    }

    fun openProject(p: Project) {
        sessionFor(p)
        prefs.remember(p)
        recent = prefs.recent()
        stack += Dest.ProjectHome(p)
    }

    fun openRun(p: Project, runId: String) {
        val s = sessionFor(p)
        s.ensureRun(runId)
        s.ensureDetail(runId)
        stack += Dest.RunPage(p, runId)
    }

    fun openAbout() {
        stack += Dest.About
    }

    /** Opens a shared or pasted W&B link (project, workspace or run). */
    fun openLink(link: String): Boolean {
        linkError = null
        if (repo == null) {
            pendingLink = link
            return true
        }
        val base = site
        val target =
            if (base != null) base.target(link)
            else Site.cloud.target(link) ?: parseTarget(link.trim().trim('/').split('/'))
        if (target == null) {
            linkError = "Not a project or run link of the connected W&B instance."
            return false
        }
        while (stack.size > 1 && stack.last() != Dest.Projects) stack.removeAt(stack.lastIndex)
        openProject(target.project)
        target.runId?.let { openRun(target.project, it) }
        return true
    }

    fun clearRecent() {
        prefs.clearRecent()
        recent = emptyList()
    }

    fun updateSettings(value: ChartSettings) {
        settings = value
        prefs.save(value)
    }

    val canGoBack: Boolean
        get() = stack.size > 1

    fun back() {
        if (stack.size <= 1) return
        stack.removeAt(stack.lastIndex)
        when (val top = stack.last()) {
            is Dest.ProjectHome -> sessionFor(top.project)
            is Dest.RunPage -> sessionFor(top.project).ensureDetail(top.runId)
            else -> if (stack.none { it is Dest.ProjectHome || it is Dest.RunPage }) session = null
        }
    }

    fun disconnect() {
        val removeSaved = !demo
        listJob?.cancel()
        repo = null
        site = null
        account = null
        session = null
        entity = ""
        projects = Listing()
        stack.clear()
        stack += Dest.Login
        authError = null
        if (removeSaved)
            authenticate {
                withContext(Dispatchers.IO) { vault.clear() }
                hasSavedSession = false
            }
    }
}
