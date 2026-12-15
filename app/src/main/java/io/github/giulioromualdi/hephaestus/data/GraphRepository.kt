package io.github.giulioromualdi.hephaestus.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

class ApiProblem(val status: Int?, message: String) : IOException(message)

/** A credential belongs to one fixed endpoint for the lifetime of this adapter. */
class GraphRepository
internal constructor(private val endpoint: HttpUrl, private val apiKey: String) : RunRepository {
    constructor(access: Access) : this(access.site.graph, access.apiKey)

    companion object {
        private const val PAGE_SIZE = 50
        private const val SPECS_PER_REQUEST = 24
        private const val MEDIA_SAMPLES = 1000
        val client: OkHttpClient =
            OkHttpClient.Builder()
                .callTimeout(40, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()

        /** Signed storage URLs may redirect; OkHttp drops Authorization on cross-host hops. */
        val downloads: OkHttpClient =
            client.newBuilder().followRedirects(true).followSslRedirects(true).build()
        private val json = "application/json; charset=utf-8".toMediaType()
        private val documents = mutableMapOf<String, String>()
    }

    override suspend fun viewer(): Account {
        val user = query("Viewer").optJSONObject("viewer") ?: throw authError()
        val name = user.text("username")
        val default = user.text("entity")
        val teams =
            user.optJSONObject("teams")?.optJSONArray("edges").objects().mapNotNull { edge ->
                edge.optJSONObject("node")?.text("name")?.takeIf(String::isNotBlank)
            }
        return Account(
            name.ifBlank { default },
            (listOf(default, name) + teams).filter(String::isNotBlank).distinct(),
        )
    }

    override suspend fun projects(entity: String, cursor: String?): Page<Project> {
        val vars = pageVars(cursor).put("entity", entity)
        return query("Projects", vars).resource("models").page(cursor) { parseProject(it, entity) }
    }

    override suspend fun project(entity: String, name: String): Project =
        parseProject(
            query("Project", JSONObject().put("entity", entity).put("project", name))
                .resource("project"),
            entity,
        )

    override suspend fun runs(project: Project, query: RunQuery, cursor: String?): Page<Run> {
        val vars =
            pageVars(cursor)
                .at(project)
                .put("filters", runFilters(query).toString())
                .put("order", runOrder(query))
                .put("summaryKeys", summaryKeys(query))
        return query("Runs", vars).resource("project").getJSONObject("runs").page(cursor, ::parseRun)
    }

    override suspend fun run(project: Project, runId: String): Run =
        parseRun(
            query("Run", JSONObject().at(project, runId).put("summaryKeys", summaryKeys(null)))
                .resource("project")
                .resource("run")
        )

    override suspend fun detail(project: Project, runId: String): Detail {
        val vars = JSONObject().at(project, runId).put("summaryKeys", summaryKeys(null))
        val data = query("RunDetail", vars).resource("project").resource("run")
        return withContext(Dispatchers.Default) { parseDetail(data) }
    }

    override suspend fun keys(project: Project, runId: String): RunKeys {
        val data = query("RunKeys", JSONObject().at(project, runId)).resource("project").resource("run")
        return withContext(Dispatchers.Default) { parseKeys(data.opt("historyKeys")) }
    }

    override suspend fun history(
        project: Project,
        runId: String,
        metrics: List<String>,
        x: XAxis,
        samples: Int,
    ): Map<String, List<Point>> {
        val result = mutableMapOf<String, List<Point>>()
        for (chunk in metrics.distinct().chunked(SPECS_PER_REQUEST)) {
            // JSONString inputs are encoded strings; the enclosing GraphQL variables are normal JSON.
            val specs = JSONArray()
            chunk.forEach { metric ->
                val keys = listOf("_step", x.key, metric).distinct()
                specs.put(JSONObject().put("keys", JSONArray(keys)).put("samples", samples).toString())
            }
            val vars = JSONObject().at(project, runId).put("specs", specs)
            val field = query("History", vars).resource("project").resource("run").opt("sampledHistory")
            result += withContext(Dispatchers.Default) { parseHistory(field, chunk, x) }
        }
        return result
    }

    override suspend fun system(project: Project, runId: String, samples: Int): Map<String, List<Point>> {
        val vars = JSONObject().at(project, runId).put("samples", samples)
        val field = query("SystemMetrics", vars).resource("project").resource("run").opt("events")
        return withContext(Dispatchers.Default) { parseEvents(field) }
    }

    override suspend fun media(project: Project, runId: String, key: String): List<MediaStep> {
        val spec = JSONObject().put("keys", JSONArray(listOf("_step", key))).put("samples", MEDIA_SAMPLES)
        val vars = JSONObject().at(project, runId).put("specs", JSONArray().put(spec.toString()))
        val field = query("History", vars).resource("project").resource("run").opt("sampledHistory")
        return withContext(Dispatchers.Default) { parseMedia(field, key) }
    }

    override suspend fun files(project: Project, runId: String, cursor: String?): Page<RunFile> {
        val data = query("RunFiles", pageVars(cursor).at(project, runId)).resource("project").resource("run")
        return data.getJSONObject("files").page(cursor) { n ->
            RunFile(n.getString("name"), n.text("sizeBytes").toLongOrNull(), n.text("mimetype"), n.text("updatedAt"))
        }
    }

    override suspend fun fileUrls(project: Project, runId: String, names: List<String>): Map<String, String> {
        if (names.isEmpty()) return emptyMap()
        val vars = JSONObject().at(project, runId).put("names", JSONArray(names.distinct()))
        val files = query("FileUrls", vars).resource("project").resource("run").optJSONObject("files")
        return files?.optJSONArray("edges").objects()
            .mapNotNull { it.optJSONObject("node") }
            .filter { it.text("directUrl").isNotBlank() }
            .associate { it.getString("name") to it.text("directUrl") }
    }

    override suspend fun text(url: String, maxBytes: Int): String {
        val target = url.toHttpUrlOrNull() ?: throw ApiProblem(null, "Invalid file URL.")
        val request =
            Request.Builder()
                .url(target)
                .apply {
                    if (target.host == endpoint.host) header("Authorization", Credentials.basic("api", apiKey))
                }
                .build()
        return withContext(Dispatchers.IO) {
            downloads.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw httpError(r.code)
                val source = r.body.source()
                source.request(maxBytes.toLong())
                val bytes = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes.toLong()))
                String(bytes, Charsets.UTF_8)
            }
        }
    }

    override suspend fun logs(project: Project, runId: String, count: Int): List<String> {
        val vars = JSONObject().at(project, runId).put("count", count)
        val lines = query("Logs", vars).resource("project").resource("run").optJSONObject("logLines")
        return lines?.optJSONArray("edges").objects().map { it.optJSONObject("node")?.text("line").orEmpty() }
    }

    override suspend fun artifacts(project: Project, runId: String): List<Artifact> {
        val run = query("Artifacts", JSONObject().at(project, runId)).resource("project").resource("run")
        fun list(key: String, output: Boolean) =
            run.optJSONObject(key)?.optJSONArray("edges").objects().mapNotNull {
                it.optJSONObject("node")?.let { n -> parseArtifact(n, output) }
            }
        return list("outputArtifacts", true) + list("inputArtifacts", false)
    }

    private fun document(operation: String): String =
        synchronized(documents) {
            documents.getOrPut(operation) {
                var text = resource("$operation.graphql")
                if ("...RunFields" in text) text += "\n" + resource("RunFields.fragment.graphql")
                text
            }
        }

    private fun resource(name: String) =
        requireNotNull(javaClass.getResourceAsStream("/graphql/$name")) { "Missing GraphQL resource: $name" }
            .bufferedReader()
            .use { it.readText() }

    private suspend fun query(operation: String, vars: JSONObject = JSONObject()): JSONObject {
        val body =
            JSONObject()
                .put("operationName", operation)
                .put("query", document(operation))
                .put("variables", vars)
        val request =
            Request.Builder()
                .url(endpoint)
                .header("Authorization", Credentials.basic("api", apiKey))
                .post(body.toString().toRequestBody(json))
                .build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val data =
                                response.use { r ->
                                    if (!r.isSuccessful) throw httpError(r.code, r.header("Retry-After"))
                                    val root = JSONObject(r.body.string())
                                    root.optJSONArray("errors")?.takeIf { it.length() > 0 }?.let { throw graphError(it) }
                                    root.getJSONObject("data")
                                }
                            continuation.resume(data)
                        } catch (e: Exception) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            )
        }
    }

    private fun pageVars(cursor: String?) =
        JSONObject().put("size", PAGE_SIZE).apply { if (cursor != null) put("cursor", cursor) }

    private fun JSONObject.at(p: Project, runId: String? = null) =
        put("entity", p.entity).put("project", p.name).apply { runId?.let { put("run", it) } }
}

private fun summaryKeys(query: RunQuery?) =
    JSONArray(listOfNotNull("_runtime", query?.sortMetric?.takeIf { it.isNotBlank() }))

internal fun runOrder(query: RunQuery): String =
    if (query.sortMetric.isNotBlank())
        (if (query.ascending) "+" else "-") + "summary_metrics." + query.sortMetric
    else query.order.api

/** MongoDB-style filter understood by `project.runs(filters:)`, as in the W&B web app. */
internal fun runFilters(query: RunQuery): JSONObject {
    val clauses = mutableListOf<JSONObject>()
    if (query.search.isNotBlank()) {
        val text = query.search.trim()
        val pattern = if (runCatching { Regex(text) }.isSuccess) text else escapeRegex(text)
        clauses += JSONObject().put("display_name", JSONObject().put("\$regex", "(?i)$pattern"))
    }
    if (query.states.isNotEmpty())
        clauses += JSONObject().put("state", JSONObject().put("\$in", JSONArray(query.states.sorted())))
    if (query.tags.isNotEmpty())
        clauses += JSONObject().put("tags", JSONObject().put("\$in", JSONArray(query.tags.sorted())))
    if (query.group.isNotBlank()) clauses += JSONObject().put("group", query.group)
    if (query.user.isNotBlank()) clauses += JSONObject().put("username", query.user)
    return when (clauses.size) {
        0 -> JSONObject()
        1 -> clauses.single()
        else -> JSONObject().put("\$and", JSONArray(clauses))
    }
}

private fun escapeRegex(text: String): String = buildString {
    for (c in text) {
        if (c in "\\^$.|?*+()[]{}") append('\\')
        append(c)
    }
}

private fun authError() = ApiProblem(401, "Invalid or expired API key. Sign in again with an active key.")

private fun httpError(code: Int, after: String? = null) =
    when (code) {
        401 -> authError()
        403 -> ApiProblem(code, "Access denied for this entity or resource.")
        404 -> ApiProblem(code, "W&B resource or endpoint not found.")
        429 ->
            ApiProblem(
                code,
                after?.toLongOrNull()?.let { "API rate limit reached. Retry in $it s." }
                    ?: "API rate limit reached. Retry later.",
            )
        in 300..399 -> ApiProblem(code, "The endpoint answered with a redirect. Check the API URL of the instance.")
        else -> ApiProblem(code, "W&B answered with HTTP $code.")
    }

private fun graphError(errors: JSONArray): ApiProblem {
    val codes = errors.objects().map { it.optJSONObject("extensions")?.text("code") }
    val message = errors.objects().firstOrNull()?.text("message").orEmpty()
    return when {
        codes.any { it == "UNAUTHENTICATED" || it == "UNAUTHORIZED" } -> authError()
        codes.any { it == "FORBIDDEN" || it == "PERMISSION_ERROR" || it == "PERMISSION_DENIED" } -> httpError(403)
        codes.contains("NOT_FOUND") || message.contains("not found", ignoreCase = true) -> httpError(404)
        codes.contains("RATE_LIMITED") -> httpError(429)
        else ->
            ApiProblem(
                null,
                "W&B rejected the query" + (if (message.isNotBlank()) ": ${message.take(160)}" else ".") +
                    " Check the instance, permissions and server version.",
            )
    }
}

private fun JSONObject.resource(key: String) =
    optJSONObject(key) ?: throw ApiProblem(404, "Resource missing or not accessible to this account.")

private fun <T> JSONObject.page(cursor: String?, transform: (JSONObject) -> T): Page<T> {
    val page = getJSONObject("pageInfo")
    val next =
        if (page.getBoolean("hasNextPage"))
            page.text("endCursor").takeIf { it.isNotBlank() && it != cursor }
                ?: throw ApiProblem(null, "W&B returned an invalid page cursor.")
        else null
    return Page(getJSONArray("edges").objects().map { transform(it.getJSONObject("node")) }, next)
}
