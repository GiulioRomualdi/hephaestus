package io.github.giulioromualdi.hephaestus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.giulioromualdi.hephaestus.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Load state of a value that is fetched once and refreshed on demand. */
data class Loadable<T>(val value: T? = null, val busy: Boolean = false, val error: String? = null)

const val DEFAULT_VISIBLE_RUNS = 5
const val MAX_VISIBLE_RUNS = 20

/**
 * Everything shown for one open project: the run list and its server-side query, which runs are
 * visible in the workspace (and their colors), and caches of per-run data shared by the
 * workspace, the compare table and run pages.
 */
class ProjectSession(val project: Project, private val repo: RunRepository, private val scope: CoroutineScope) {
    var query by mutableStateOf(RunQuery())
        private set

    var runs by mutableStateOf(Listing<Run>())
        private set

    /** Run ids drawn in the workspace, in selection order. */
    val visible = mutableStateListOf<String>()
    private var userPicked = false

    /** Every run seen in this session, including runs opened from a link. */
    val known = mutableStateMapOf<String, Run>()
    private val colors = mutableStateMapOf<String, Int>()

    val keys = mutableStateMapOf<String, Loadable<RunKeys>>()
    val details = mutableStateMapOf<String, Loadable<Detail>>()
    val system = mutableStateMapOf<String, Loadable<Map<String, List<Point>>>>()
    val media = mutableStateMapOf<String, Loadable<List<MediaStep>>>()

    /** History points by [historyKey]; errors by the same key. */
    val history = mutableStateMapOf<String, List<Point>>()
    val historyBusy = mutableStateMapOf<String, Boolean>()
    val historyErrors = mutableStateMapOf<String, String>()

    /** Signed download URLs expire after about an hour. */
    private val urls = mutableMapOf<String, Pair<String, Long>>()

    /** Expanded workspace sections by "scope|section"; absent means the default. */
    val expanded = mutableStateMapOf<String, Boolean>()

    /** Periodic refresh of running runs while a workspace is on screen. */
    var live by mutableStateOf(false)

    /** Bumped by refreshes; screens use it to re-request what they display. */
    var revision by mutableIntStateOf(0)
        private set

    private var listJob: Job? = null

    /** Cache keys whose value is kept on screen but must be fetched again. */
    private val stale = mutableSetOf<String>()
    private val gate = Semaphore(4)

    fun color(runId: String): Int = colors.getOrPut(runId) { colors.size }

    fun run(runId: String): Run? = known[runId]

    val visibleRuns: List<Run>
        get() = visible.mapNotNull { known[it] }

    fun updateQuery(value: RunQuery) {
        if (value == query) return
        query = value
        loadRuns()
    }

    fun loadRuns(more: Boolean = false) {
        val current = runs
        if (more && (current.busy || current.next == null)) return
        if (!more) listJob?.cancel()
        val q = query
        val cursor = if (more) current.next else null
        runs = current.copy(busy = true, error = null)
        listJob =
            scope.launch {
                try {
                    val page = repo.runs(project, q, cursor)
                    page.rows.forEach(::remember)
                    val rows = (if (more) current.rows + page.rows else page.rows).distinctBy { it.id }
                    runs = Listing(rows = rows, next = page.next)
                    if (!userPicked && visible.isEmpty())
                        rows.take(DEFAULT_VISIBLE_RUNS).forEach { visible += it.id }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runs = current.copy(busy = false, error = messageFor(e), failedMore = more)
                }
            }
    }

    fun remember(run: Run) {
        known[run.id] = run
        color(run.id)
    }

    fun toggle(runId: String) {
        userPicked = true
        if (runId in visible) visible.remove(runId) else if (visible.size < MAX_VISIBLE_RUNS) visible += runId
    }

    fun showOnly(ids: List<String>) {
        userPicked = true
        visible.clear()
        visible.addAll(ids.distinct().take(MAX_VISIBLE_RUNS))
    }

    /** Fetches a run opened from a link that is not part of the loaded list. */
    fun ensureRun(runId: String) {
        if (known.containsKey(runId)) return
        scope.launch {
            try {
                remember(repo.run(project, runId))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureDetail(runId)
            }
        }
    }

    /** Loads [key] of the cache [name] into [map] unless it is loaded, loading, or fresh. */
    private fun <T> load(
        name: String,
        map: MutableMap<String, Loadable<T>>,
        key: String,
        force: Boolean,
        request: suspend () -> T,
        onValue: (T) -> Unit = {},
    ) {
        val current = map[key]
        val staleKey = "$name:$key"
        if (current?.busy == true || (!force && staleKey !in stale && current?.value != null)) return
        stale.remove(staleKey)
        map[key] = (current ?: Loadable()).copy(busy = true, error = null)
        scope.launch {
            try {
                val value = gate.withPermit { request() }
                map[key] = Loadable(value)
                onValue(value)
            } catch (e: CancellationException) {
                map[key] = (map[key] ?: Loadable()).copy(busy = false)
                throw e
            } catch (e: Exception) {
                map[key] = Loadable(current?.value, error = messageFor(e))
            }
        }
    }

    fun ensureKeys(runIds: Collection<String>, force: Boolean = false) =
        runIds.forEach { id -> load("keys", keys, id, force, { repo.keys(project, id) }) }

    fun ensureDetail(runId: String, force: Boolean = false) =
        load("details", details, runId, force, { repo.detail(project, runId) }) { d ->
            remember(d.run)
            keys[runId] = Loadable(d.keys)
        }

    fun ensureSystem(runIds: Collection<String>, force: Boolean = false) =
        runIds.forEach { id -> load("system", system, id, force, { repo.system(project, id, 500) }) }

    fun ensureMedia(runId: String, key: String, force: Boolean = false) =
        load("media", media, "$runId|$key", force, { repo.media(project, runId, key) })

    fun historyKey(runId: String, metric: String, s: ChartSettings) = "$runId|${s.xAxis.key}|${s.samples}|$metric"

    fun ensureHistory(runIds: Collection<String>, metrics: List<String>, s: ChartSettings, force: Boolean = false) {
        for (runId in runIds) {
            val available = keys[runId]?.value?.numeric?.toSet()
            val wanted =
                metrics.filter { m ->
                    val k = historyKey(runId, m, s)
                    (available == null || m in available) && historyBusy[k] != true && (force || k !in history || k in stale)
                }
            if (wanted.isEmpty()) continue
            wanted.forEach { historyBusy[historyKey(runId, it, s)] = true }
            scope.launch {
                try {
                    val data = gate.withPermit { repo.history(project, runId, wanted, s.xAxis, s.samples) }
                    for (m in wanted) {
                        val k = historyKey(runId, m, s)
                        history[k] = data[m].orEmpty()
                        historyErrors.remove(k)
                        stale.remove(k)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    wanted.forEach { historyErrors[historyKey(runId, it, s)] = messageFor(e) }
                } finally {
                    wanted.forEach { historyBusy.remove(historyKey(runId, it, s)) }
                }
            }
        }
    }

    suspend fun fileUrl(runId: String, path: String): String? {
        val key = "$runId|$path"
        urls[key]?.let { (url, at) -> if (System.currentTimeMillis() - at < 40 * 60_000) return url }
        val url = repo.fileUrls(project, runId, listOf(path))[path] ?: return null
        urls[key] = url to System.currentTimeMillis()
        return url
    }

    suspend fun text(url: String, maxBytes: Int): String = repo.text(url, maxBytes)

    suspend fun files(runId: String, cursor: String?) = repo.files(project, runId, cursor)

    suspend fun logs(runId: String, count: Int) = repo.logs(project, runId, count)

    suspend fun artifacts(runId: String) = repo.artifacts(project, runId)

    /** Marks data of [runIds] as outdated; screens re-request it on the next [revision]. */
    fun refresh(runIds: Collection<String> = visible.toList()) {
        val ids = runIds.toSet()
        fun mark(name: String, map: Map<String, *>, belongs: (String) -> Boolean) =
            map.keys.filter(belongs).forEach { stale += "$name:$it" }
        stale += history.keys.filter { it.substringBefore('|') in ids }
        historyErrors.keys.filter { it.substringBefore('|') in ids }.forEach { historyErrors.remove(it) }
        mark("system", system) { it in ids }
        mark("media", media) { it.substringBefore('|') in ids }
        mark("keys", keys) { it in ids }
        ids.filter { details.containsKey(it) }.forEach { ensureDetail(it, force = true) }
        ensureKeys(ids.filter { keys.containsKey(it) })
        // States and runtimes change while runs are live.
        ids.filter { !details.containsKey(it) }.forEach { id ->
            scope.launch {
                try {
                    remember(repo.run(project, id))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The next refresh retries; the cached run stays on screen.
                }
            }
        }
        revision++
    }
}
