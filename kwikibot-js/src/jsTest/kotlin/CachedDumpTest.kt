import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** What the package's dump functions do, against a dump server that has one small release of one wiki. */
class CachedDumpTest {

    private val contact = "https://example.org/TestBot"

    private val body =
        "<mediawiki><siteinfo><sitename>Test</sitename><dbname>w</dbname></siteinfo>" +
            "<page><title>Volcano</title><ns>0</ns><id>1</id>" +
            "<revision><id>10</id><text>lava</text></revision></page>" +
            "<page><title>Talk:Volcano</title><ns>1</ns><id>2</id>" +
            "<revision><id>11</id><text>t</text></revision></page></mediawiki>"

    private val file = "w-2026-11-01-p1p2.xml"

    private val base = "/other/mediawiki_content_current/w"

    private val asked = mutableListOf<String>()

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        asked += path
        when (path) {
            "$base/" -> respond("""<a href="2026-10-01/">x</a> <a href="2026-11-01/">x</a>""")
            "$base/2026-11-01/xml/bzip2/SHA256SUMS" -> respond("${sha256(body)}  $file\n")
            "$base/2026-11-01/xml/bzip2/" ->
                respond(
                    """<a href="$file">$file</a>   08-Nov-2026 09:22   ${body.encodeToByteArray().size}"""
                )
            "$base/2026-11-01/xml/bzip2/$file" -> respond(body)
            else -> respond("", HttpStatusCode.NotFound)
        }
    }

    @Test
    fun `a release is listed then fetched into the cache and read from there`() = runTest {
        if (!hasFileSystem()) return@runTest
        val root = directory()
        val heard = mutableListOf<DumpProgress>()
        val options =
            optionsOf<FetchDumpOptions>(
                "contact" to contact,
                "cache" to root,
                "onProgress" to { progress: DumpProgress -> heard += progress },
            )

        withContext(Dispatchers.Default) {
            dumpDates("w", contact, null, engine).await().toList() shouldBe listOf("2026-11-01", "2026-10-01")
            val release = latestDump("w", contact, null, engine).await()!!
            listOf<Any?>(
                release.set,
                release.date,
                release.files.single().name,
                release.files.single().sha256,
            ) shouldBe listOf("current", "2026-11-01", file, sha256(body))

            val dump = fetchDump("w", options, engine).await()

            listOf<Any?>(dump.wiki, dump.set, dump.date, dump.isComplete, dump.isReadOnly) shouldBe
                listOf("w", "current", "2026-11-01", true, false)
            heard.last().filesDone shouldBe 1
            dump.pages().take().map { it.title } shouldBe listOf("Volcano", "Talk:Volcano")
            dump.pages(arrayOf(1)).take().single().text shouldBe "t"
            dump.siteInfo()?.siteName shouldBe "Test"
            shouldThrow<UnsupportedOperationException> { dump.pagesByTitle(arrayOf("Volcano")) }
            asked.clear()
            fetchDump("w", options, engine).await().directory shouldBe dump.directory
            asked shouldBe
                listOf("$base/", "$base/2026-11-01/xml/bzip2/SHA256SUMS", "$base/2026-11-01/xml/bzip2/")
        }
    }

    @Test
    fun `the cache is listed found checked pruned and emptied`() = runTest {
        if (!hasFileSystem()) return@runTest
        val root = directory()
        val options = optionsOf<FetchDumpOptions>("contact" to contact, "cache" to root, "date" to "20261101")

        withContext(Dispatchers.Default) {
            val dump = fetchDump("w", options, engine).await()

            cachedDumps(root).single().date shouldBe "2026-11-01"
            findDump("w", cache = root)?.directory shouldBe dump.directory
            findDump("w", literal("articles"), cache = root) shouldBe null
            dump.verify().await().toList() shouldBe emptyList()
            val fs: dynamic = js("process.getBuiltinModule('fs')")
            fs.writeFileSync(dump.files.single(), body.replace("lava", "LAVA"))
            dump.verify().await().toList() shouldBe listOf(file)
            findDump("w", cache = root) shouldBe null
            fetchDump("w", options, engine).await().isComplete shouldBe true
            pruneDumps(optionsOf("keep" to 0, "dryRun" to true, "cache" to root))
                .await()
                .single()
                .date shouldBe "2026-11-01"
            cachedDumps(root).size shouldBe 1
            cachedDumps(root).single().remove().await()
            cachedDumps(root).size shouldBe 0
        }
    }

    @Test
    fun `a set nobody has heard of and too many connections are refused`() = runTest {
        if (!hasFileSystem()) return@runTest
        val root = directory()

        shouldThrow<IllegalArgumentException> { findDump("w", literal("stubs"), cache = root) }
            .message
            .orEmpty() shouldContain "current, history, articles or multistream"
        withContext(Dispatchers.Default) {
            shouldThrow<IllegalArgumentException> {
                fetchDump("w", optionsOf("contact" to contact, "cache" to root, "connections" to 4), engine)
                    .await()
            }
        }
        asked shouldBe emptyList()
    }

    private fun directory(): String {
        val os: dynamic = js("process.getBuiltinModule('os')")
        val fs: dynamic = js("process.getBuiltinModule('fs')")
        return fs.mkdtempSync(os.tmpdir() + "/kwikibot-dumps-").unsafeCast<String>()
    }

    private fun sha256(text: String): String {
        val crypto: dynamic = js("process.getBuiltinModule('crypto')")
        return crypto.createHash("sha256").update(text).digest("hex").unsafeCast<String>()
    }
}
