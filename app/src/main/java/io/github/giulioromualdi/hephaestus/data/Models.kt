package io.github.giulioromualdi.hephaestus.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** API and web bases of one W&B installation (multi-tenant cloud, dedicated or self-hosted). */
class Site private constructor(val api: HttpUrl, val web: HttpUrl) {
    val graph: HttpUrl
        get() = path(api, "graphql")

    fun project(p: Project): HttpUrl = path(web, p.entity, p.name)

    fun workspace(p: Project): HttpUrl = path(web, p.entity, p.name, "workspace")

    fun run(p: Project, runId: String): HttpUrl = path(web, p.entity, p.name, "runs", runId)

    fun apiKeyPage(): HttpUrl = path(web, "authorize")

    /** Resolves a pasted or shared W&B link to a project or run of this installation. */
    fun target(link: String): Target? {
        val url = link.trim().toHttpUrlOrNull() ?: return null
        val cloudAlias = web.host == cloud.web.host && url.host in setOf("wandb.ai", "api.wandb.ai")
        if (url.host != web.host && url.host != api.host && !cloudAlias) return null
        val prefix = web.pathSegments.filter(String::isNotEmpty)
        var segments = url.pathSegments.filter(String::isNotEmpty)
        if (!cloudAlias && segments.take(prefix.size) == prefix) segments = segments.drop(prefix.size)
        return parseTarget(segments)
    }

    companion object {
        val cloud = parse("https://api.forge.coreweave.com", "https://forge.coreweave.com/wandb")

        fun parse(api: String, web: String) = Site(base(api), base(web))

        private fun base(value: String): HttpUrl {
            val url = value.trim().toHttpUrlOrNull()
            require(
                url != null &&
                    url.isHttps &&
                    url.username.isEmpty() &&
                    url.password.isEmpty() &&
                    url.query == null &&
                    url.fragment == null
            ) {
                "Enter an HTTPS URL without credentials, query or fragment."
            }
            return url
        }

        private fun path(base: HttpUrl, vararg parts: String): HttpUrl =
            base
                .newBuilder()
                .apply {
                    for (part in parts) {
                        require(part.isNotBlank() && part != "." && part != "..") {
                            "Invalid W&B identifier."
                        }
                        addPathSegment(part)
                    }
                }
                .build()
    }
}

/** A project, optionally narrowed to one run, extracted from a W&B link. */
data class Target(val project: Project, val runId: String?)

private val reserved = setOf("runs", "workspace", "sweeps", "artifacts", "reports", "table", "overview")

internal fun parseTarget(segments: List<String>): Target? {
    val runs = segments.indexOf("runs")
    if (runs >= 2) {
        val project = Project(segments[runs - 2], segments[runs - 1])
        return Target(project, segments.getOrNull(runs + 1)?.takeIf { it.isNotBlank() })
    }
    if (segments.size < 2 || segments[0] in reserved || segments[1] in reserved) return null
    return Target(Project(segments[0], segments[1]), null)
}

class Access(val site: Site, val apiKey: String)

private val keyAssignment = Regex("""^(?:export\s+)?WANDB_API_KEY\s*=\s*""")
private val keyChars = Regex("""[A-Za-z0-9_-]+""")

/**
 * Returns the W&B API key contained in [text] (a bare key or a `WANDB_API_KEY=...` line), or null.
 * Follows the SDK's format check: an optional `prefix-` and a secret of 40+ word characters.
 */
fun extractApiKey(text: String?): String? {
    val candidate = text?.trim()?.replace(keyAssignment, "")?.trim()?.trim('"', '\'')?.trim() ?: return null
    val secret = candidate.substringAfter('-')
    return candidate.takeIf { it.length <= 200 && keyChars.matches(it) && secret.length >= 40 }
}

data class Account(val username: String, val entities: List<String>)

data class Project(
    val entity: String,
    val name: String,
    val description: String = "",
    val runCount: Int? = null,
    val lastActive: String = "",
    val access: String = "",
) {
    val key: String
        get() = "$entity/$name"
}

data class Run(
    val id: String,
    val name: String,
    val state: String,
    val createdAt: String,
    val heartbeatAt: String = "",
    val tags: List<String> = emptyList(),
    val group: String = "",
    val jobType: String = "",
    val notes: String = "",
    val user: String = "",
    val sweep: String = "",
    /** Only the keys requested by [RunQuery.summaryKeys] plus `_runtime`. */
    val summary: Map<String, Double> = emptyMap(),
) {
    val running: Boolean
        get() = state.lowercase() in setOf("running", "pending", "preempting")

    val runtimeSeconds: Double?
        get() = summary["_runtime"]
}

enum class RunOrder(val label: String, val api: String) {
    NEWEST("Newest first", "-created_at"),
    OLDEST("Oldest first", "+created_at"),
    NAME("Name A→Z", "+display_name"),
    HEARTBEAT("Last update", "-heartbeat_at"),
}

/** Server-side run selection. Everything here maps onto `project.runs(filters, order)`. */
data class RunQuery(
    val search: String = "",
    val states: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val group: String = "",
    val user: String = "",
    val order: RunOrder = RunOrder.NEWEST,
    /** Sorting by a summary metric overrides [order]; descending unless [ascending]. */
    val sortMetric: String = "",
    val ascending: Boolean = false,
) {
    val active: Boolean
        get() = search.isNotBlank() || states.isNotEmpty() || tags.isNotEmpty() || group.isNotBlank() || user.isNotBlank()
}

data class RunInfo(
    val host: String = "",
    val program: String = "",
    val args: List<String> = emptyList(),
    val os: String = "",
    val python: String = "",
    val gpu: String = "",
    val gpuCount: Int = 0,
    val gitRemote: String = "",
    val gitCommit: String = "",
    val historyLineCount: Long = 0,
    val logLineCount: Long = 0,
    val fileCount: Int = 0,
)

/** History key schema of a run: numeric keys become line plots, media keys become media panels. */
data class RunKeys(val numeric: List<String>, val media: Map<String, String>, val lastStep: Long)

data class Detail(
    val run: Run,
    val info: RunInfo,
    val config: Map<String, String>,
    val summary: Map<String, String>,
    val keys: RunKeys,
)

/** One sample: [x] is the chosen x-axis value, [step] the W&B `_step`. */
data class Point(val x: Double, val step: Long, val value: Double)

enum class AxisKind {
    STEP,
    RUNTIME,
    TIMESTAMP,
    METRIC,
}

data class XAxis(val key: String) {
    val kind: AxisKind
        get() =
            when (key) {
                "_step" -> AxisKind.STEP
                "_runtime" -> AxisKind.RUNTIME
                "_timestamp" -> AxisKind.TIMESTAMP
                else -> AxisKind.METRIC
            }

    val label: String
        get() =
            when (kind) {
                AxisKind.STEP -> "Step"
                AxisKind.RUNTIME -> "Relative time"
                AxisKind.TIMESTAMP -> "Wall time"
                AxisKind.METRIC -> key
            }

    companion object {
        val STEP = XAxis("_step")
        val RUNTIME = XAxis("_runtime")
        val TIMESTAMP = XAxis("_timestamp")
    }
}

/** A file reference inside a media history entry (`image-file`, `video-file`, ...). */
data class MediaFile(val path: String, val type: String, val caption: String = "")

data class MediaStep(val step: Long, val files: List<MediaFile>)

data class RunFile(val name: String, val bytes: Long?, val mime: String, val updatedAt: String)

data class Artifact(
    val name: String,
    val type: String,
    val version: String,
    val size: Long?,
    val createdAt: String,
    val aliases: List<String>,
    val output: Boolean,
)

data class Page<T>(val rows: List<T>, val next: String?)

interface RunRepository {
    suspend fun viewer(): Account

    suspend fun projects(entity: String, cursor: String?): Page<Project>

    suspend fun project(entity: String, name: String): Project

    suspend fun runs(project: Project, query: RunQuery, cursor: String?): Page<Run>

    suspend fun run(project: Project, runId: String): Run

    suspend fun detail(project: Project, runId: String): Detail

    suspend fun keys(project: Project, runId: String): RunKeys

    /** Sampled history for several numeric keys of one run, in a single request when possible. */
    suspend fun history(
        project: Project,
        runId: String,
        metrics: List<String>,
        x: XAxis,
        samples: Int,
    ): Map<String, List<Point>>

    /** System metrics (`system.*`) against relative time in seconds. */
    suspend fun system(project: Project, runId: String, samples: Int): Map<String, List<Point>>

    suspend fun media(project: Project, runId: String, key: String): List<MediaStep>

    suspend fun files(project: Project, runId: String, cursor: String?): Page<RunFile>

    /** Short-lived download URLs for the given run files. Missing files are omitted. */
    suspend fun fileUrls(project: Project, runId: String, names: List<String>): Map<String, String>

    /** UTF-8 text of a file, truncated to [maxBytes]. */
    suspend fun text(url: String, maxBytes: Int): String

    /** The last [count] console lines. */
    suspend fun logs(project: Project, runId: String, count: Int): List<String>

    suspend fun artifacts(project: Project, runId: String): List<Artifact>
}
