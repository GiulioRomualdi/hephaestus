package io.github.giulioromualdi.hephaestus.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal fun JSONObject.text(key: String): String = if (!has(key) || isNull(key)) "" else get(key).toString()

internal fun JSONArray?.objects(): List<JSONObject> =
    (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }

/** W&B returns JSONString fields either as encoded strings or as plain JSON. */
internal fun decoded(value: Any?): Any? =
    if (value is String && (value.trimStart().startsWith('{') || value.trimStart().startsWith('[')))
        JSONTokener(value).nextValue()
    else value

internal fun objectOrEmpty(value: Any?): JSONObject =
    when (val parsed = decoded(value)) {
        null,
        JSONObject.NULL -> JSONObject()
        is JSONObject -> parsed
        else -> throw JSONException("Invalid W&B object")
    }

private val numericTypes = setOf("number", "int", "float", "integer", "double")

internal fun parseProject(n: JSONObject, entity: String) =
    Project(
        n.text("entityName").ifBlank { entity },
        n.getString("name"),
        n.text("description"),
        n.text("runCount").toIntOrNull(),
        n.text("lastActive"),
        n.text("access"),
    )

internal fun parseRun(n: JSONObject): Run {
    val id = n.getString("name") // URL slug; GraphQL `id` is an opaque node identifier.
    val tags = n.optJSONArray("tags") ?: JSONArray()
    val summary = objectOrEmpty(n.opt("summaryMetrics"))
    return Run(
        id = id,
        name = n.text("displayName").ifBlank { id },
        state = n.text("state"),
        createdAt = n.text("createdAt"),
        heartbeatAt = n.text("heartbeatAt"),
        tags = (0 until tags.length()).map { tags.getString(it) },
        group = n.text("group"),
        jobType = n.text("jobType"),
        notes = n.text("notes"),
        user = n.optJSONObject("user")?.text("username").orEmpty(),
        sweep = n.optJSONObject("sweep")?.text("name").orEmpty(),
        summary =
            summary.keys().asSequence().mapNotNull { k ->
                (summary.opt(k) as? Number)?.toDouble()?.takeIf { it.isFinite() }?.let { k to it }
            }.toMap(),
    )
}

/** Splits `historyKeys` into plottable numeric keys and media keys with their `_type`. */
internal fun parseKeys(raw: Any?): RunKeys {
    val root = objectOrEmpty(raw)
    val info = root.optJSONObject("keys") ?: JSONObject()
    val numeric = mutableListOf<String>()
    val media = sortedMapOf<String, String>()
    for (key in info.keys()) {
        // `system/...` keys index the system-metrics event stream, which `events` serves.
        if (key.startsWith('_') || key.startsWith("system/") || key.startsWith("system.")) continue
        val types = info.optJSONObject(key)?.optJSONArray("typeCounts").objects().map { it.text("type") }
        when {
            types.isEmpty() || types.any { it in numericTypes } -> numeric += key
            else -> types.firstOrNull { it in MEDIA_TYPES }?.let { media[key] = it }
        }
    }
    return RunKeys(numeric.sorted(), media, root.text("lastStep").toDoubleOrNull()?.toLong() ?: 0)
}

/** History value types rendered as media panels. */
val MEDIA_TYPES =
    setOf(
        "image-file",
        "images/separated",
        "video-file",
        "videos",
        "audio-file",
        "audio",
        "table-file",
        "html-file",
        "plotly-file",
        "object3D-file",
        "molecule-file",
        "bokeh-file",
    )

/** Flattens nested objects to dotted keys, as in the W&B runs table. */
internal fun flatten(source: JSONObject, config: Boolean): Map<String, String> {
    val out = sortedMapOf<String, String>()
    fun visit(prefix: String, value: Any?) {
        when {
            value is JSONObject && value.length() == 0 -> out[prefix] = "{}"
            value is JSONObject && value.has("_type") -> out[prefix] = value.toString()
            value is JSONObject ->
                for (k in value.keys()) visit(if (prefix.isEmpty()) k else "$prefix.$k", value.get(k))
            value is JSONArray -> out[prefix] = value.toString()
            value == null || value == JSONObject.NULL -> out[prefix] = "null"
            else -> out[prefix] = value.toString()
        }
    }
    for (key in source.keys()) {
        if (config && key == "_wandb") continue
        val raw = source.get(key)
        val unwrapped = if (config && raw is JSONObject && raw.has("value")) raw.get("value") else raw
        visit(key, decoded(unwrapped))
    }
    return out
}

internal fun parseDetail(n: JSONObject): Detail {
    val runInfo = n.optJSONObject("runInfo") ?: JSONObject()
    val git = runInfo.optJSONObject("git") ?: JSONObject()
    val args = runInfo.optJSONArray("args")
    val info =
        RunInfo(
            host = n.text("host"),
            program = runInfo.text("program"),
            args = (0 until (args?.length() ?: 0)).map { args!!.get(it).toString() },
            os = runInfo.text("os"),
            python = runInfo.text("python"),
            gpu = runInfo.text("gpu"),
            gpuCount = runInfo.text("gpuCount").toIntOrNull() ?: 0,
            gitRemote = git.text("remote"),
            gitCommit = git.text("commit").ifBlank { n.text("commit") },
            historyLineCount = n.text("historyLineCount").toLongOrNull() ?: 0,
            logLineCount = n.text("logLineCount").toLongOrNull() ?: 0,
            fileCount = n.text("fileCount").toIntOrNull() ?: 0,
        )
    val summary = objectOrEmpty(n.opt("fullSummary"))
    val run = parseRun(n)
    val runtime = (summary.opt("_runtime") as? Number)?.toDouble()
    return Detail(
        if (runtime != null) run.copy(summary = run.summary + ("_runtime" to runtime)) else run,
        info,
        flatten(objectOrEmpty(n.opt("config")), config = true),
        flatten(summary, config = false).filterKeys { !it.startsWith("_wandb") },
        parseKeys(n.opt("historyKeys")),
    )
}

private fun rowsOf(bucket: Any?): List<JSONObject> {
    val rows = decoded(bucket) as? JSONArray ?: return emptyList()
    return (0 until rows.length()).mapNotNull { decoded(rows.opt(it)) as? JSONObject }
}

/** One `sampledHistory` bucket per requested metric, in request order. */
internal fun parseHistory(raw: Any?, metrics: List<String>, x: XAxis): Map<String, List<Point>> {
    val buckets = decoded(raw) as? JSONArray ?: throw JSONException("sampledHistory")
    return metrics.withIndex().associate { (i, metric) ->
        val byX = sortedMapOf<Double, Point>()
        for (row in rowsOf(buckets.opt(i))) {
            val step = (row.opt("_step") as? Number)?.toLong() ?: continue
            val xv = (row.opt(x.key) as? Number)?.toDouble() ?: continue
            val value = (row.opt(metric) as? Number)?.toDouble() ?: continue
            if (xv.isFinite() && value.isFinite()) byX[xv] = Point(xv, step, value)
        }
        metric to byX.values.toList()
    }
}

/** System metric events: numeric `system.*` keys against `_runtime` seconds. */
internal fun parseEvents(raw: Any?): Map<String, List<Point>> {
    val rows = rowsOf(raw)
    val out = sortedMapOf<String, MutableList<Point>>()
    for (row in rows.sortedBy { (it.opt("_runtime") as? Number)?.toDouble() ?: 0.0 }) {
        val t = (row.opt("_runtime") as? Number)?.toDouble() ?: continue
        for (key in row.keys()) {
            if (!key.startsWith("system.")) continue
            val v = (row.opt(key) as? Number)?.toDouble() ?: continue
            if (v.isFinite()) out.getOrPut(key) { mutableListOf() } += Point(t, 0, v)
        }
    }
    return out
}

private fun mediaFiles(value: JSONObject): List<MediaFile> {
    val type = value.text("_type")
    val captions = value.optJSONArray("captions")
    fun caption(i: Int) = captions?.optString(i).orEmpty().takeUnless { it == "null" }.orEmpty()
    return when {
        value.has("path") -> listOf(MediaFile(value.getString("path"), type, value.text("caption")))
        value.has("filenames") -> {
            val names = value.getJSONArray("filenames")
            val kind = if (type.startsWith("video")) "video-file" else "image-file"
            (0 until names.length()).map { i ->
                val name = names.getString(i)
                val path = if (name.startsWith("media/")) name else "media/images/$name"
                MediaFile(path, kind, caption(i))
            }
        }
        else ->
            listOfNotNull(value.optJSONArray("audio"), value.optJSONArray("videos"))
                .flatMap { it.objects() }
                .flatMap(::mediaFiles)
    }
}

internal fun parseMedia(raw: Any?, key: String): List<MediaStep> {
    val buckets = decoded(raw) as? JSONArray ?: throw JSONException("sampledHistory")
    val bySteps = sortedMapOf<Long, MediaStep>()
    for (row in rowsOf(buckets.opt(0))) {
        val step = (row.opt("_step") as? Number)?.toLong() ?: continue
        val value = decoded(row.opt(key)) as? JSONObject ?: continue
        val files = mediaFiles(value)
        if (files.isNotEmpty()) bySteps[step] = MediaStep(step, files)
    }
    return bySteps.values.toList()
}

internal fun parseArtifact(n: JSONObject, output: Boolean) =
    Artifact(
        name = n.optJSONObject("artifactSequence")?.text("name").orEmpty(),
        type = n.optJSONObject("artifactType")?.text("name").orEmpty(),
        version = "v" + n.text("versionIndex"),
        size = n.text("size").toLongOrNull(),
        createdAt = n.text("createdAt"),
        aliases = n.optJSONArray("aliases").objects().map { it.text("alias") }.filter(String::isNotBlank),
        output = output,
    )
