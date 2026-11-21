import com.fenakhay.kwikibot.testkit.Cassette as ClientCassette
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.coroutines.await
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path

class CassetteTest {

    private val contact = "https://example.org/TestBot"

    private val login = BotPassword("TestBot", "task", "secret")

    private fun settings(cassette: Cassette): ConnectOptions =
        optionsOf(
            "throttle" to optionsOf<ThrottleOptions>("read" to 0.0, "write" to 0.0),
            "retry" to optionsOf<RetryOptions>("maxRetries" to 0),
            "login" to login,
            "cassette" to cassette,
        )

    private fun directory(): String {
        val os: dynamic = js("process.getBuiltinModule('os')")
        val fs: dynamic = js("process.getBuiltinModule('fs')")
        return fs.mkdtempSync(os.tmpdir() + "/kwikibot-cassette-").unsafeCast<String>()
    }

    private fun read(path: String): String {
        val fs: dynamic = js("process.getBuiltinModule('fs')")
        return fs.readFileSync(path, "utf8").unsafeCast<String>()
    }

    /** Logs in, reads a page and edits it, through [cassette]: everything the session saw. */
    private suspend fun session(cassette: Cassette): List<Any?> {
        val wiki = connectWith("test.example.org", contact, settings(cassette)).await()
        val page = wiki.page("Volcano").await()
        val saved = wiki.edit("Volcano", "tephra", "naming it", page?.revision).await()
        wiki.close()
        return listOf(wiki.user.name, page?.text, saved.status, saved.revision)
    }

    @Test
    fun `a session recorded through the cassette option replays without the wiki`() = runTest {
        if (!hasFileSystem()) return@runTest
        val mock = MockWiki(mapOf("Volcano" to "ash"))
        val path = directory() + "/session.json"

        val recorder = Cassette(ClientCassette.record(Path(path), mock.engine))
        recorder.isRecording shouldBe true
        recorder.path shouldBe path
        val recorded = session(recorder)
        recorder.save().await()
        recorder.close()
        val sent = mock.requests.size

        val player = Cassette.replay(path)
        player.isRecording shouldBe false
        session(player) shouldBe recorded
        player.close()

        recorded shouldBe listOf("TestBot", "ash", "saved", 9002.0)
        mock.requests.size shouldBe sent
        val text = read(path)
        text shouldNotContain "\"secret\""
        text shouldNotContain "lgpassword"
        text shouldContain "\"csrftoken\": \"[redacted]+\\\\\""
    }

    @Test
    fun `an auto cassette records first and replays after`() = runTest {
        if (!hasFileSystem()) return@runTest
        val path = directory() + "/auto.json"

        val first = Cassette.auto(path)
        first.isRecording shouldBe true
        first.save().await()
        first.close()

        val second = Cassette.auto(path)
        second.isRecording shouldBe false
        second.close()
        Cassette.record(path).isRecording shouldBe true
    }

    @Test
    fun `a cassette needs a filesystem`() {
        if (hasFileSystem()) return
        shouldThrow<IllegalStateException> { Cassette.record("x.json") }.message shouldContain "Node only"
        shouldThrow<IllegalStateException> { Cassette.replay("x.json") }
        shouldThrow<IllegalStateException> { Cassette.auto("x.json") }
    }
}
