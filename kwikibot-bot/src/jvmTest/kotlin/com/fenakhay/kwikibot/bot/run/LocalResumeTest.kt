package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.net.URI
import java.nio.file.Files
import java.util.UUID
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.time.Duration
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/**
 * A run stopped partway, resumed, and then retried for what failed, against the MediaWiki release
 * `.github/mediawiki/start.sh` starts in Docker and `KWIKI_MEDIAWIKI` points at. Without that variable it is
 * skipped. The wiki is a throwaway, so this writes to it.
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "KWIKI_MEDIAWIKI", matches = "https?://.+")
class LocalResumeTest {

    private fun onLocalWiki(block: suspend (Wiki) -> Unit): Unit = runBlocking {
        val url = URI(System.getenv("KWIKI_MEDIAWIKI"))
        val endpoint =
            ApiEndpoint(
                server = url.authority,
                scriptPath = url.path.orEmpty().trimEnd('/'),
                secure = url.scheme == "https",
            )
        val config =
            WikiConfig(
                userAgent = UserAgent("kwikibot-localtest", "0.1.0", "https://github.com/fenakhay/kwikibot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO),
            )
        val credentials =
            Credentials.BotPassword(
                account = environment("KWIKI_MEDIAWIKI_ACCOUNT") ?: "Admin",
                botName = environment("KWIKI_MEDIAWIKI_BOT") ?: "kwikibot",
                password = environment("KWIKI_MEDIAWIKI_BOT_PASSWORD") ?: "kwikibotkwikibotkwikibotkwikibot",
            )
        WikiClient(config, credentials).use { client -> block(client.wiki(endpoint)) }
    }

    private fun environment(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

    /** Five new pages that say `start`, by title. */
    private suspend fun startPages(wiki: Wiki): List<String> {
        val run = UUID.randomUUID().toString().take(8)
        val titles = (1..5).map { "Kwikibot resume $run $it" }
        for (title in titles) {
            wiki.pages
                .edit(wiki.ref(title)) {
                    text = "start"
                    summary = "kwikibot resume test page"
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()
        }
        return titles
    }

    @Test
    fun `a run stopped partway resumes without redoing a page and then retries only what failed`() =
        onLocalWiki { wiki ->
            val titles = startPages(wiki)
            val refs = titles.map { wiki.ref(it) }
            val broken = refs[3]
            var breaking = true
            val transformed = mutableListOf<String>()
            val directory = Files.createTempDirectory("kwikibot-resume")
            val state = Path(directory.toString())

            fun BotRunBuilder.marking() {
                source(refs.asFlow())
                dryRun = false
                readConcurrency = 1
                transform { page ->
                    transformed += page.ref.title.text
                    if (page.ref.title == broken.title && breaking)
                        Edit("never saved", "mark", createOnly = true)
                    else Edit(page.text + " marked", "mark")
                }
            }

            val stopped =
                RunState(state, "1").use {
                    wiki.botRun(StopPolicy.NONE) {
                        marking()
                        this.state = it
                        maxEdits = 2
                    }
                }
            stopped.saved shouldBe 2
            stopped.stopped shouldBe true
            directory.resolve("state.json").readText() shouldContain "\"wiki\":\"${wiki.id}\""
            val savedFirst = refs.take(2).map { checkNotNull(wiki.pages.content(it)).revisionId }

            transformed.clear()
            val resumed =
                RunState(state, "1").use {
                    wiki.botRun(StopPolicy.NONE) {
                        marking()
                        this.state = it
                        resume = true
                    }
                }
            resumed.resumed shouldBe 2
            transformed shouldBe titles.drop(2)
            refs.take(2).map { checkNotNull(wiki.pages.content(it)).revisionId } shouldBe savedFirst
            resumed.refused shouldBe 1
            resumed.problems.single().shouldBeInstanceOf<PageOutcome.Refused>().ref.title shouldBe
                broken.title
            resumed.saved shouldBe 2
            RunState(state).use { it.failedPages() } shouldBe listOf(broken)

            breaking = false
            transformed.clear()
            val retried =
                RunState(state, "1").use {
                    wiki.botRun(StopPolicy.NONE) {
                        marking()
                        this.state = it
                        retryFailures = true
                    }
                }
            transformed shouldBe listOf(broken.title.text)
            retried.saved shouldBe 1
            checkNotNull(wiki.pages.content(broken)).text shouldBe "start marked"
            RunState(state).use { it.failedPages() } shouldBe emptyList()
            refs.map { checkNotNull(wiki.pages.content(it)).text }.toSet() shouldBe setOf("start marked")
        }
}
