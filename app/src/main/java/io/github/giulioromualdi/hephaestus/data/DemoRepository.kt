package io.github.giulioromualdi.hephaestus.data

import java.time.Instant
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Synthetic and deterministic. Every demo screen works with the device offline. */
class DemoRepository : RunRepository {
    private val lab = "acme-ml"
    private val projects =
        mapOf(
            lab to
                listOf(
                    Project(lab, "image-classifier", "ResNet and ViT on a 100-class benchmark", 6, "2026-12-12T08:30:00Z", "PRIVATE"),
                    Project(lab, "text-summarizer", "Fine-tuning a small language model", 6, "2026-12-09T10:00:00Z", "PRIVATE"),
                    Project(lab, "speech-commands", "", 6, "2026-11-28T16:00:00Z", "PRIVATE"),
                ),
            "demo-user" to listOf(Project("demo-user", "playground", "Scratch experiments", 6, "2026-12-01T12:00:00Z", "PUBLIC")),
        )
    private val titles =
        listOf("resnet50-baseline", "resnet50-mixup", "vit-small", "vit-distilled", "resnet50-seed-72", "resnet50-seed-83")
    private val states = listOf("running", "finished", "finished", "crashed", "finished", "running")
    private val numeric =
        listOf(
            "train/loss",
            "train/accuracy",
            "val/loss",
            "val/accuracy",
            "val/top5_accuracy",
            "optim/learning_rate",
            "optim/grad_norm",
            "perf/samples_per_sec",
            "perf/step_time",
        )

    private fun index(runId: String) = runId.substringAfter('-').toInt()

    private fun row(i: Int): Run {
        val created = "2026-12-${(12 - i).toString().padStart(2, '0')}T08:30:00Z"
        val steps = lastStep(i + 1)
        return Run(
            id = "run-${i + 1}",
            name = titles[i],
            state = states[i],
            createdAt = created,
            heartbeatAt = Instant.parse(created).plusSeconds((steps * 1.4).toLong()).toString(),
            tags = listOf(if (i in 2..3) "transformer" else "cnn", "benchmark"),
            group = if (i in 2..3) "vit" else "resnet",
            jobType = "train",
            notes = if (i == 1) "Mixup with alpha 0.2; compare against the baseline." else "",
            user = if (i == 3) "colleague" else "demo",
            summary = mapOf("_runtime" to steps * 1.4),
        )
    }

    private fun lastStep(variant: Int) = (96L - variant * 4) * (112 + variant * 9)

    override suspend fun viewer() = Account("demo", projects.keys.toList())

    override suspend fun projects(entity: String, cursor: String?) = page(projects[entity].orEmpty(), cursor)

    override suspend fun project(entity: String, name: String) =
        projects[entity]?.firstOrNull { it.name == name } ?: throw ApiProblem(404, "Demo project not found.")

    override suspend fun runs(project: Project, query: RunQuery, cursor: String?): Page<Run> {
        val search = query.search.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() ?: Regex(Regex.escape(it), RegexOption.IGNORE_CASE) }
        var rows =
            titles.indices.map(::row).filter { r ->
                (search == null || search.containsMatchIn(r.name)) &&
                    (query.states.isEmpty() || r.state in query.states) &&
                    (query.tags.isEmpty() || r.tags.any { it in query.tags }) &&
                    (query.group.isBlank() || r.group == query.group) &&
                    (query.user.isBlank() || r.user == query.user)
            }
        if (query.sortMetric.isNotBlank()) {
            val withValue = rows.map { r -> r.copy(summary = r.summary + (query.sortMetric to last(r.id, query.sortMetric))) }
            rows = withValue.sortedBy { it.summary[query.sortMetric] }.let { if (query.ascending) it else it.reversed() }
        } else
            rows =
                when (query.order) {
                    RunOrder.NEWEST,
                    RunOrder.HEARTBEAT -> rows
                    RunOrder.OLDEST -> rows.reversed()
                    RunOrder.NAME -> rows.sortedBy { it.name }
                }
        return page(rows, cursor)
    }

    override suspend fun run(project: Project, runId: String) = row(index(runId) - 1)

    private fun last(runId: String, metric: String) = series(index(runId), metric, XAxis.STEP).lastOrNull()?.value ?: 0.0

    override suspend fun detail(project: Project, runId: String): Detail {
        val i = index(runId)
        val run = row(i - 1)
        val summary =
            numeric.associateWith { String.format(Locale.US, "%.4f", last(runId, it)) } +
                mapOf("_step" to lastStep(i).toString(), "_runtime" to String.format(Locale.US, "%.1f", lastStep(i) * 1.4))
        return Detail(
            run,
            RunInfo(
                host = "gpu-node-0$i",
                program = "train.py",
                args = listOf("model=${if (i in 3..4) "vit_small" else "resnet50"}", "seed=${41 + i}", "batch_size=256"),
                os = "Linux-6.8.0-x86_64-with-glibc2.39",
                python = "CPython 3.11.9",
                gpu = "Example GPU 48 GB",
                gpuCount = 1,
                gitRemote = "https://github.com/example/image-classifier.git",
                gitCommit = "3f2c9a1b7d4e5f60718293a4b5c6d7e8f9012345",
                historyLineCount = lastStep(i) / (112 + i * 9),
                logLineCount = 4,
                fileCount = 4,
            ),
            sortedMapOf(
                "seed" to (41 + i).toString(),
                "data.batch_size" to "256",
                "data.image_size" to "224",
                "model.name" to if (i in 3..4) "vit_small" else "resnet50",
                "optimizer.learning_rate" to "0.001",
                "optimizer.weight_decay" to if (i == 2) "0.0005" else "0.0001",
                "augment.mixup" to if (i == 2) "0.2" else "0",
            ),
            summary.toSortedMap(),
            keys(project, runId),
        )
    }

    override suspend fun keys(project: Project, runId: String) = RunKeys(numeric.sorted(), emptyMap(), lastStep(index(runId)))

    private fun series(variant: Int, metric: String, x: XAxis): List<Point> {
        if (metric !in numeric) return emptyList()
        val created = Instant.parse(row(variant - 1).createdAt).epochSecond.toDouble()
        return (0..(96 - variant * 4)).map { i ->
            val step = i * (112L + variant * 9)
            val progress = 1 - exp(-step / (3450.0 + variant * 350))
            val noise = sin(i * 0.67 + variant) + 0.48 * sin(i * 1.63)
            val value =
                when (metric) {
                    "train/loss" -> 4.6 * (1 - progress) + 0.35 + noise * 0.06
                    "train/accuracy" -> 0.02 + progress * (0.86 - variant * 0.01) + noise * 0.012
                    "val/loss" -> 4.6 * (1 - progress) + 0.6 + variant * 0.02 + noise * 0.05
                    "val/accuracy" -> 0.02 + progress * (0.74 + variant * 0.006) + noise * 0.01
                    "val/top5_accuracy" -> 0.06 + progress * (0.86 + variant * 0.004) + noise * 0.006
                    "optim/learning_rate" -> 1e-3 * exp(-step / 20000.0)
                    "optim/grad_norm" -> 0.6 + 2.4 * (1 - progress) + noise * 0.12
                    "perf/samples_per_sec" -> 1850.0 + variant * 60 + noise * 40
                    else -> 0.138 - variant * 0.002 + noise * 0.004
                }
            val xv =
                when (x.kind) {
                    AxisKind.STEP -> step.toDouble()
                    AxisKind.RUNTIME -> step * 1.4
                    AxisKind.TIMESTAMP -> created + step * 1.4
                    AxisKind.METRIC -> step * 256.0
                }
            Point(xv, step, value)
        }
    }

    override suspend fun history(project: Project, runId: String, metrics: List<String>, x: XAxis, samples: Int) =
        metrics.associateWith { series(index(runId), it, x) }

    override suspend fun system(project: Project, runId: String, samples: Int): Map<String, List<Point>> {
        val variant = index(runId)
        val end = lastStep(variant) * 1.4
        val times = (0..60).map { it * end / 60 }
        fun wave(base: Double, amplitude: Double, f: Double) = times.mapIndexed { i, t -> Point(t, 0, max(0.0, base + amplitude * sin(i * f + variant))) }
        return sortedMapOf(
            "system.gpu.0.gpu" to wave(88.0, 8.0, 0.9),
            "system.gpu.0.temp" to wave(62.0, 4.0, 0.3),
            "system.gpu.0.powerWatts" to wave(240.0, 30.0, 0.7),
            "system.cpu" to wave(35.0, 10.0, 0.5),
            "system.memory_percent" to wave(41.0, 2.0, 0.2),
        )
    }

    override suspend fun media(project: Project, runId: String, key: String) = emptyList<MediaStep>()

    override suspend fun files(project: Project, runId: String, cursor: String?) =
        page(
            listOf(
                RunFile("config.yaml", 1732, "text/yaml", "2026-12-12T08:30:00Z"),
                RunFile("checkpoints/model.safetensors", 97_812_480, "application/octet-stream", "2026-12-12T08:30:00Z"),
                RunFile("media/images/predictions_1000.png", 342_177, "image/png", "2026-12-12T08:30:00Z"),
                RunFile("output.log", 4_210, "text/plain", "2026-12-12T08:30:00Z"),
                RunFile("wandb-summary.json", 326, "application/json", "2026-12-12T08:30:00Z"),
            ),
            cursor,
        )

    override suspend fun fileUrls(project: Project, runId: String, names: List<String>) = emptyMap<String, String>()

    override suspend fun text(url: String, maxBytes: Int): String = throw ApiProblem(null, "File content is not available in the offline demo.")

    override suspend fun logs(project: Project, runId: String, count: Int): List<String> {
        val variant = index(runId)
        return (1..12).flatMap { it ->
            val epoch = lastStep(variant) / (112 + variant * 9) - 12 + it
            listOf(
                "\u001b[1mEpoch $epoch\u001b[0m",
                "  train/loss    ${String.format(Locale.US, "%.4f", last(runId, "train/loss") + (12 - it) * 0.01)}",
                "  val/accuracy  ${String.format(Locale.US, "%.4f", last(runId, "val/accuracy") - (12 - it) * 0.002)}",
                "  epoch time    1${it % 10}0 s",
            )
        }.takeLast(count)
    }

    override suspend fun artifacts(project: Project, runId: String) =
        listOf(Artifact("model-${titles[index(runId) - 1]}", "model", "v3", 8_941_568, "2026-12-12T09:30:00Z", listOf("latest", "best"), true))

    private fun <T> page(items: List<T>, cursor: String?): Page<T> {
        val start = cursor?.toIntOrNull() ?: 0
        val end = minOf(items.size, start + 4)
        return Page(items.subList(start.coerceAtMost(end), end), end.takeIf { it < items.size }?.toString())
    }
}
