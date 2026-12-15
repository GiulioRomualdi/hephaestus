package io.github.giulioromualdi.hephaestus.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Non-secret preferences: recent projects and chart settings. Excluded from backups. */
class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("hephaestus", Context.MODE_PRIVATE)

    private fun projects(key: String): List<Project> =
        runCatching {
                JSONArray(prefs.getString(key, "[]")).objects().map {
                    Project(it.getString("entity"), it.getString("name"), it.optString("description"), it.optInt("runs", -1).takeIf { n -> n >= 0 })
                }
            }
            .getOrDefault(emptyList())

    private fun store(key: String, list: List<Project>) {
        val array = JSONArray()
        list.forEach { p ->
            array.put(JSONObject().put("entity", p.entity).put("name", p.name).put("description", p.description).apply { p.runCount?.let { put("runs", it) } })
        }
        prefs.edit().putString(key, array.toString()).apply()
    }

    fun recent(): List<Project> = projects("recent")

    fun remember(project: Project) =
        store("recent", (listOf(project.copy(lastActive = "", access = "")) + recent()).distinctBy { it.key }.take(8))

    /** Panel keys pinned to the top of a project's workspace. */
    fun pinned(project: Project): Set<String> =
        runCatching { JSONArray(prefs.getString("pins/" + project.key, "[]")).let { a -> (0 until a.length()).map(a::getString).toSet() } }
            .getOrDefault(emptySet())

    fun setPinned(project: Project, keys: Set<String>) =
        prefs.edit().putString("pins/" + project.key, JSONArray(keys.sorted()).toString()).apply()

    /** Panels per page chosen for workspace sections of a project; absent means all on one page. */
    fun pageSizes(project: Project): Map<String, Int> =
        runCatching { JSONObject(prefs.getString("pages/" + project.key, "{}")).let { o -> o.keys().asSequence().associateWith(o::getInt) } }
            .getOrDefault(emptyMap())

    fun setPageSizes(project: Project, sizes: Map<String, Int>) =
        prefs.edit().putString("pages/" + project.key, JSONObject(sizes).toString()).apply()

    /** Starred projects, newest first, across all entities. */
    fun favorites(): List<Project> = projects("favorites")

    fun setFavorite(project: Project, on: Boolean) {
        val rest = favorites().filterNot { it.key == project.key }
        store("favorites", if (on) listOf(project.copy(lastActive = "", access = "")) + rest else rest)
    }

    fun clearRecent() = prefs.edit().remove("recent").apply()

    /** The entity whose projects were shown last, so the app reopens where the user left off. */
    var lastEntity: String
        get() = prefs.getString("entity", "").orEmpty()
        set(value) = prefs.edit().putString("entity", value).apply()

    fun settings(): ChartSettings =
        ChartSettings(
            smoothing = prefs.getFloat("smoothing", 0f),
            xAxis = XAxis(prefs.getString("x", "_step") ?: "_step"),
            logY = prefs.getBoolean("logY", false),
            samples = prefs.getInt("samples", 500),
            showRaw = prefs.getBoolean("raw", true),
            columns = prefs.getInt("columns", 0),
        )

    fun save(s: ChartSettings) =
        prefs
            .edit()
            .putFloat("smoothing", s.smoothing)
            .putString("x", s.xAxis.key)
            .putBoolean("logY", s.logY)
            .putInt("samples", s.samples)
            .putBoolean("raw", s.showRaw)
            .putInt("columns", s.columns)
            .apply()
}

/** Workspace-wide line plot settings, mirroring the W&B workspace settings drawer. */
data class ChartSettings(
    val smoothing: Float = 0f,
    val xAxis: XAxis = XAxis.STEP,
    val logY: Boolean = false,
    val samples: Int = 500,
    val showRaw: Boolean = true,
    /** 0 picks the column count from the screen width. */
    val columns: Int = 0,
)
