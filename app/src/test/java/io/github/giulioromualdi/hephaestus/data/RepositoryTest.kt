package io.github.giulioromualdi.hephaestus.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var api: GraphRepository
    private val project = Project("my-team", "vision")
    private val runId = "k3f90"

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = GraphRepository(server.url("/graphql"), "fixture-key")
    }

    @After fun tearDown() = server.shutdown()

    private fun respond(data: String) = server.enqueue(MockResponse().setBody("{\"data\":$data}"))

    private fun sentVariables() = JSONObject(server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()).getJSONObject("variables")

    @Test
    fun viewerUsesBoundCredentialsAndChoosesDefaultEntity() = runBlocking {
        respond("""{"viewer":{"username":"me","entity":"lab","teams":{"edges":[{"node":{"name":"lab"}},{"node":{"name":"other"}}]}}}""")
        assertEquals(Account("me", listOf("lab", "me", "other")), api.viewer())
        val req = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/graphql", req.path)
        assertEquals(Credentials.basic("api", "fixture-key"), req.getHeader("Authorization"))
        val body = JSONObject(req.body.readUtf8())
        assertEquals("Viewer", body.getString("operationName"))
        assertFalse(body.toString().contains("fixture-key"))
    }

    @Test
    fun projectsFollowOpaqueCursorsAndKeepMetadata() = runBlocking {
        respond(
            """{"models":{"edges":[{"node":{"name":"p","entityName":"lab","description":"d","runCount":12,"lastActive":"2026-12-01T00:00:00Z","access":"PRIVATE"}}],"pageInfo":{"hasNextPage":true,"endCursor":"opaque=="}}}"""
        )
        val first = api.projects("lab", null)
        assertEquals(Project("lab", "p", "d", 12, "2026-12-01T00:00:00Z", "PRIVATE"), first.rows.single())
        assertEquals("opaque==", first.next)
        respond("""{"models":{"edges":[],"pageInfo":{"hasNextPage":false,"endCursor":null}}}""")
        assertNull(api.projects("lab", first.next).next)
        server.takeRequest()
        assertEquals("opaque==", sentVariables().getString("cursor"))
    }

    @Test
    fun repeatedCursorRaisesAVisibleError() {
        respond("""{"models":{"edges":[],"pageInfo":{"hasNextPage":true,"endCursor":"same"}}}""")
        assertThrows(ApiProblem::class.java) { runBlocking { api.projects("lab", "same") } }
    }

    @Test
    fun runListingSendsServerSideFiltersAndSummaryKeys() = runBlocking {
        respond(
            """{"project":{"runs":{"edges":[{"node":{"id":"opaque==","name":"k3f90","displayName":"Display name","tags":["baseline"],"state":"running","group":"g","user":{"username":"me"},"summaryMetrics":"{\"_runtime\":90.5,\"val/accuracy\":0.75}"}}],"pageInfo":{"hasNextPage":false}}}}"""
        )
        val query = RunQuery(search = "seed-4[0-9]", states = setOf("running"), user = "me", sortMetric = "val/accuracy")
        val r = api.runs(project, query, null).rows.single()
        assertEquals(runId, r.id)
        assertEquals("Display name", r.name)
        assertEquals("g", r.group)
        assertEquals(90.5, r.runtimeSeconds!!, 0.0)
        assertEquals(0.75, r.summary["val/accuracy"]!!, 0.0)
        val vars = sentVariables()
        assertEquals("-summary_metrics.val/accuracy", vars.getString("order"))
        assertEquals(listOf("_runtime", "val/accuracy"), vars.getJSONArray("summaryKeys").toList())
        val clauses = JSONObject(vars.getString("filters")).getJSONArray("\$and")
        assertEquals("(?i)seed-4[0-9]", clauses.getJSONObject(0).getJSONObject("display_name").getString("\$regex"))
        assertEquals(listOf("running"), clauses.getJSONObject(1).getJSONObject("state").getJSONArray("\$in").toList())
        assertEquals("me", clauses.getJSONObject(2).getString("username"))
    }

    @Test
    fun invalidRegexSearchIsMatchedLiterally() {
        val filter = runFilters(RunQuery(search = "seed(1"))
        assertEquals("(?i)seed\\(1", filter.getJSONObject("display_name").getString("\$regex"))
        assertEquals(0, runFilters(RunQuery()).length())
        assertEquals("+display_name", runOrder(RunQuery(order = RunOrder.NAME)))
    }

    @Test
    fun detailFlattensConfigAndSplitsHistoryKeys() = runBlocking {
        val node =
            JSONObject()
                .put("name", runId)
                .put("fullSummary", """{"val/accuracy":2.1,"_runtime":12.5,"video":{"_type":"video-file","path":"media/videos/v.mp4"}}""")
                .put("config", """{"seed":{"desc":null,"value":72},"data":{"value":{"batch_size":256,"augment":{"mixup":-0.1}}},"layers":{"value":[256,128]},"_wandb":{"value":{"cli_version":"0.20"}}}""")
                .put("runInfo", JSONObject("""{"program":"train.py","args":["a=1"],"gpu":"G","gpuCount":2,"git":{"remote":"https://github.com/x/y.git","commit":"abc"}}"""))
                .put(
                    "historyKeys",
                    JSONObject(
                        """{"lastStep":99,"keys":{"val/accuracy":{"typeCounts":[{"type":"number"}]},"Video":{"typeCounts":[{"type":"video-file"}]},"system/gpu.0.gpu":{"typeCounts":[{"type":"number"}]},"_step":{"typeCounts":[{"type":"number"}]}}}"""
                    ),
                )
        respond(JSONObject().put("project", JSONObject().put("run", node)).toString())
        val d = api.detail(project, runId)
        assertEquals("72", d.config["seed"])
        assertEquals("256", d.config["data.batch_size"])
        assertEquals("-0.1", d.config["data.augment.mixup"])
        assertEquals(2, JSONArray(d.config["layers"]).length())
        assertFalse(d.config.keys.any { it.startsWith("_wandb") })
        assertEquals(listOf("val/accuracy"), d.keys.numeric)
        assertEquals(mapOf("Video" to "video-file"), d.keys.media)
        assertEquals(99L, d.keys.lastStep)
        assertEquals(12.5, d.run.runtimeSeconds!!, 0.0)
        assertEquals(listOf("a=1"), d.info.args)
        assertEquals("abc", d.info.gitCommit)
    }

    @Test
    fun historyBatchesOneSpecPerMetricOnTheChosenAxis() = runBlocking {
        respond(
            """{"project":{"run":{"sampledHistory":[[{"_step":2,"_runtime":20.0,"a":9.0},{"_step":1,"_runtime":10.0,"a":"NaN"},{"_step":0,"_runtime":5.0,"a":1}],"[{\"_step\":3,\"_runtime\":30,\"b\":-3}]"]}}}"""
        )
        val data = api.history(project, runId, listOf("a", "b"), XAxis.RUNTIME, 300)
        assertEquals(listOf(Point(5.0, 0, 1.0), Point(20.0, 2, 9.0)), data["a"])
        assertEquals(listOf(Point(30.0, 3, -3.0)), data["b"])
        val specs = sentVariables().getJSONArray("specs")
        assertEquals(2, specs.length())
        val first = JSONObject(specs.getString(0))
        assertEquals(listOf("_step", "_runtime", "a"), first.getJSONArray("keys").toList())
        assertEquals(300, first.getInt("samples"))
    }

    @Test
    fun mediaEntriesResolveVideosAndImageLists() {
        val raw =
            JSONArray().put(
                JSONArray()
                    .put(JSONObject("""{"_step":6,"Video":{"_type":"video-file","path":"media/videos/Video_6.mp4","size":1}}"""))
                    .put(JSONObject("""{"_step":9,"Video":{"_type":"images/separated","filenames":["Video_9_0.png","media/images/Video_9_1.png"],"captions":["left",null]}}"""))
                    .put(JSONObject("""{"_step":12}"""))
            )
        val steps = parseMedia(raw, "Video")
        assertEquals(listOf(6L, 9L), steps.map { it.step })
        assertEquals(MediaFile("media/videos/Video_6.mp4", "video-file"), steps[0].files.single())
        assertEquals(listOf("media/images/Video_9_0.png", "media/images/Video_9_1.png"), steps[1].files.map { it.path })
        assertEquals("left", steps[1].files[0].caption)
    }

    @Test
    fun systemEventsBecomeSeriesAgainstRuntime() {
        val events =
            JSONArray()
                .put("""{"_runtime":60,"system.gpu.0.gpu":90,"system.cpu":12,"_wandb":true}""")
                .put("""{"_runtime":30,"system.gpu.0.gpu":80}""")
        val series = parseEvents(events)
        assertEquals(listOf(30.0, 60.0), series["system.gpu.0.gpu"]!!.map { it.x })
        assertEquals(setOf("system.cpu", "system.gpu.0.gpu"), series.keys)
    }

    @Test
    fun fileUrlsAndTextDownloadAuthenticateOnlyAgainstTheApiHost() = runBlocking {
        respond("""{"project":{"run":{"files":{"edges":[{"node":{"name":"output.log","directUrl":"${server.url("/files/output.log")}"}}]}}}}""")
        val urls = api.fileUrls(project, runId, listOf("output.log", "missing.txt"))
        assertEquals(setOf("output.log"), urls.keys)
        server.takeRequest()
        server.enqueue(MockResponse().setBody("x".repeat(100)))
        assertEquals("x".repeat(10), api.text(urls.getValue("output.log"), 10))
        assertEquals(Credentials.basic("api", "fixture-key"), server.takeRequest().getHeader("Authorization"))

        val storage = MockWebServer().apply { start() }
        try {
            storage.enqueue(MockResponse().setBody("signed"))
            val otherHost = if (server.hostName == "127.0.0.1") "localhost" else "127.0.0.1"
            assertEquals("signed", api.text("http://$otherHost:${storage.port}/bucket/file?sig=1", 100))
            assertNull(storage.takeRequest().getHeader("Authorization"))
        } finally {
            storage.shutdown()
        }
    }

    @Test
    fun fileMetadataHandlesLargeAndUnknownSizes() = runBlocking {
        respond(
            """{"project":{"run":{"files":{"edges":[{"node":{"name":"checkpoint.pt","sizeBytes":"4289000234"}},{"node":{"name":"pending.log","sizeBytes":null}}],"pageInfo":{"hasNextPage":true,"endCursor":"files-next"}}}}}"""
        )
        val page = api.files(project, runId, null)
        assertEquals(4_289_000_234L, page.rows.first().bytes)
        assertNull(page.rows[1].bytes)
        assertEquals("files-next", page.next)
    }

    @Test
    fun nullProjectAndGraphqlErrorsAreNotEmptyLists() {
        respond("""{"project":null}""")
        assertEquals(404, assertThrows(ApiProblem::class.java) { runBlocking { api.runs(project, RunQuery(), null) } }.status)
        server.enqueue(MockResponse().setBody("""{"data":null,"errors":[{"message":"access denied","extensions":{"code":"FORBIDDEN"}}]}"""))
        assertEquals(403, assertThrows(ApiProblem::class.java) { runBlocking { api.viewer() } }.status)
    }

    @Test
    fun statusesDistinguishExpiredKeyAndThrottling() {
        for (code in listOf(401, 403, 429)) {
            server.enqueue(MockResponse().setResponseCode(code).setHeader("Retry-After", "30"))
            val error = assertThrows(ApiProblem::class.java) { runBlocking { api.viewer() } }
            assertEquals(code, error.status)
            if (code == 429) assertTrue(error.message!!.contains("30 s"))
        }
    }

    @Test
    fun redirectNeverForwardsTheCredential() {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", other.url("/other")))
            assertEquals(307, assertThrows(ApiProblem::class.java) { runBlocking { api.viewer() } }.status)
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun webLinksKeepInstancePrefixAndResolveSharedUrls() {
        val site = Site.parse("https://api.example.test/base/", "https://example.test/portal/wandb/")
        assertEquals("/base/graphql", site.graph.encodedPath)
        assertEquals("/portal/wandb/my-team/space%20project/workspace", site.workspace(Project("my-team", "space project")).encodedPath)
        assertEquals("/portal/wandb/my-team/vision/runs/k3f90", site.run(project, runId).encodedPath)
        assertEquals(Target(project, "k3f90"), site.target("https://example.test/portal/wandb/my-team/vision/runs/k3f90/logs?nw=1"))
        assertEquals(Target(project, null), site.target("https://example.test/portal/wandb/my-team/vision/workspace?nw=x"))
        assertNull(site.target("https://elsewhere.test/my-team/vision"))
        assertNull(site.target("https://example.test/portal/wandb/my-team"))
        assertEquals(
            Target(Project("acme", "proj"), null),
            Site.cloud.target("https://forge.coreweave.com/wandb/acme/proj"),
        )
        assertEquals(Target(Project("acme", "proj"), "r1"), Site.cloud.target("https://wandb.ai/acme/proj/runs/r1"))
        assertNull(site.target("https://wandb.ai/acme/proj"))
        assertThrows(IllegalArgumentException::class.java) { Site.parse("http://unsafe.test", "https://example.test") }
        assertThrows(IllegalArgumentException::class.java) { Site.parse("https://user:pass@unsafe.test", "https://example.test") }
    }

    @Test
    fun apiKeysAreRecognisedLikeTheSdkDoes() {
        val key = "0123456789abcdef0123456789abcdef01234567"
        assertEquals(key, extractApiKey("  $key\n"))
        assertEquals(key, extractApiKey("export WANDB_API_KEY=\"$key\""))
        assertEquals("local-$key", extractApiKey("WANDB_API_KEY=local-$key"))
        assertNull(extractApiKey("ab-" + key.drop(2))) // secret after the prefix is too short
        assertNull(extractApiKey("https://example.com/$key"))
        assertNull(extractApiKey("hello world"))
        assertNull(extractApiKey(null))
    }

    @Test
    fun demoSuppliesDistinctSeriesFiltersAndASecondPage() = runBlocking {
        val demo = DemoRepository()
        val p = demo.projects(demo.viewer().entities.first(), null).rows.first()
        val first = demo.runs(p, RunQuery(), null)
        val next = demo.runs(p, RunQuery(), first.next)
        assertTrue(first.rows.intersect(next.rows.toSet()).isEmpty())
        assertNull(next.next)
        val a = demo.history(p, first.rows[0].id, listOf("val/accuracy"), XAxis.STEP, 500).getValue("val/accuracy")
        val b = demo.history(p, first.rows[1].id, listOf("val/accuracy"), XAxis.STEP, 500).getValue("val/accuracy")
        assertNotEquals(a.last().step, b.last().step)
        assertEquals(listOf("crashed"), demo.runs(p, RunQuery(states = setOf("crashed")), null).rows.map { it.state })
        assertTrue(demo.history(p, first.rows[0].id, listOf("missing"), XAxis.STEP, 500).getValue("missing").isEmpty())
    }

    private fun JSONArray.toList() = (0 until length()).map { get(it).toString() }
}
