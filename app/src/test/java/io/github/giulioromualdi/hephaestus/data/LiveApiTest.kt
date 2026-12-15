package io.github.giulioromualdi.hephaestus.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in check of [GraphRepository] against a real W&B server. Runs only when both variables are
 * set, for example:
 *
 *     WANDB_API_KEY=... HEPHAESTUS_LIVE_PROJECT=team/project ./gradlew testDebugUnitTest --tests '*LiveApiTest'
 *
 * Optional: HEPHAESTUS_LIVE_API and HEPHAESTUS_LIVE_WEB for dedicated or self-hosted instances.
 */
class LiveApiTest {
    @Test
    fun everyRepositoryCallWorksOnARealProject() = runBlocking {
        val key = System.getenv("WANDB_API_KEY").orEmpty()
        val target = System.getenv("HEPHAESTUS_LIVE_PROJECT").orEmpty()
        assumeTrue("Set WANDB_API_KEY and HEPHAESTUS_LIVE_PROJECT to run", key.isNotBlank() && '/' in target)
        val site =
            System.getenv("HEPHAESTUS_LIVE_API")?.let { Site.parse(it, System.getenv("HEPHAESTUS_LIVE_WEB") ?: it) } ?: Site.cloud
        val api = GraphRepository(Access(site, key))
        val (entity, name) = target.split('/', limit = 2)

        val viewer = api.viewer()
        println("viewer ${viewer.username}, entities ${viewer.entities}")
        val project = api.project(entity, name)
        println("project ${project.key}: ${project.runCount} runs")
        assertTrue(api.projects(entity, null).rows.isNotEmpty())

        val runs = api.runs(project, RunQuery(), null)
        assertTrue(runs.rows.isNotEmpty())
        val sorted = api.runs(project, RunQuery(states = setOf("finished", "crashed", "running")), null).rows
        assertTrue(sorted.all { it.state in setOf("finished", "crashed", "running") })
        val run = runs.rows.first()
        println("latest run ${run.name} (${run.id}) ${run.state}, runtime ${run.runtimeSeconds}")

        val detail = api.detail(project, run.id)
        println("detail: ${detail.config.size} config, ${detail.summary.size} summary, ${detail.keys.numeric.size} metrics, media ${detail.keys.media}")
        assertTrue(detail.keys.numeric.isNotEmpty())
        val metric = detail.keys.numeric.first()
        val sortedByMetric = api.runs(project, RunQuery(sortMetric = metric), null).rows
        assertTrue(sortedByMetric.isNotEmpty())

        val metrics = detail.keys.numeric.take(30)
        for (axis in listOf(XAxis.STEP, XAxis.RUNTIME, XAxis.TIMESTAMP)) {
            val history = api.history(project, run.id, metrics, axis, 200)
            assertEquals(metrics.toSet(), history.keys)
            val nonEmpty = history.values.count { it.isNotEmpty() }
            println("history on ${axis.label}: $nonEmpty/${metrics.size} metrics with points, ${history.values.sumOf { it.size }} points")
            assertTrue(nonEmpty > 0)
            assertTrue(history.values.all { s -> s.zipWithNext().all { (a, b) -> a.x < b.x } })
        }

        val system = api.system(project, run.id, 100)
        println("system: ${system.size} series, e.g. ${system.keys.take(3)}")

        val files = api.files(project, run.id, null)
        println("files: ${files.rows.size} on the first page")
        val small = files.rows.firstOrNull { (it.bytes ?: 0) in 1..200_000 && previewable(it.name) }
        if (small != null) {
            val url = api.fileUrls(project, run.id, listOf(small.name))[small.name]
            assertNotNull(url)
            val text = api.text(url!!, 2000)
            println("downloaded ${small.name}: ${text.length} chars")
            assertTrue(text.isNotEmpty())
        }

        println("logs: ${api.logs(project, run.id, 20).size} lines")
        println("artifacts: ${api.artifacts(project, run.id).size}")

        // Media: find a run that logged media and resolve one file.
        val withMedia = runs.rows.take(20).firstNotNullOfOrNull { r ->
            api.keys(project, r.id).media.entries.firstOrNull()?.let { r to it }
        }
        if (withMedia != null) {
            val (r, entry) = withMedia
            val steps = api.media(project, r.id, entry.key)
            println("media ${entry.key} (${entry.value}) in ${r.name}: ${steps.size} steps, last ${steps.lastOrNull()}")
            assertTrue(steps.isNotEmpty())
            val path = steps.last().files.first().path
            assertNotNull(api.fileUrls(project, r.id, listOf(path))[path])
        } else println("no media keys in the first 20 runs")
    }

    private fun previewable(name: String) = name.substringAfterLast('.') in setOf("txt", "json", "yaml", "log", "diff", "patch", "md")
}
