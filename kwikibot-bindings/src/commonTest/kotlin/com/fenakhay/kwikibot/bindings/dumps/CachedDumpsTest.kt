package com.fenakhay.kwikibot.bindings.dumps

import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.model.dump.DumpSet
import com.fenakhay.kwikibot.client.model.dump.WikimediaDumps
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.ktor.client.engine.mock.MockEngine
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory

/** Naming a dump, its day and the cache it is kept in, and reaching Wikimedia's dumps, as a binding does. */
class CachedDumpsTest {

    @Test
    fun `a dump set is the current pages unless named and a name that is none is refused`() {
        dumpSetNamed(null) shouldBe DumpSet.Export.CURRENT
        dumpSetNamed("History") shouldBe DumpSet.Export.HISTORY
        dumpSetNamed("multistream") shouldBe DumpSet.Legacy.MULTISTREAM
        assertFailsWith<IllegalArgumentException> { dumpSetNamed("weekly") }.message shouldBe
            "unknown dump set 'weekly'; use current, history, articles or multistream"
    }

    @Test
    fun `a day is written with or without dashes and anything else is refused`() {
        dumpDateOf(null) shouldBe null
        dumpDateOf("2026-11-01") shouldBe LocalDate(2026, 11, 1)
        dumpDateOf("20261101") shouldBe LocalDate(2026, 11, 1)
        for (text in listOf("20261301", "2026-13-01", "yesterday")) {
            assertFailsWith<IllegalArgumentException> { dumpDateOf(text) }.message shouldBe
                "expected a date such as 2026-11-01, not '$text'"
        }
    }

    @Test
    fun `the cache is the directory given or else the usual one when there is one`() {
        val root = Path(SystemTemporaryDirectory, "kwikibot-dumps")
        val usual = DumpCache(Path(SystemTemporaryDirectory, "kwikibot-usual-dumps"), emptyList())

        dumpCacheAt(root.toString()).root shouldBe root
        dumpCacheAt(null) { usual } shouldBeSameInstanceAs usual
        assertFailsWith<IllegalStateException> { dumpCacheAt(null) { null } }.message shouldBe
            "no directory to keep dumps in: give one, or set ${DumpCache.CACHE_VARIABLE}"
    }

    @Test
    fun `wikimedia's dumps are reached two files at a time from wikimedia itself unless told`() = runTest {
        val engine = MockEngine { error("nothing is downloaded") }

        withWikimediaDumps("ops@example.org") { it.connections to it.mirror } shouldBe
            (WikimediaDumps.DEFAULT_CONNECTIONS to null)
        withWikimediaDumps("ops@example.org", "https://mirror.example.org/", 3, engine) {
            it.connections to it.mirror
        } shouldBe (3 to "https://mirror.example.org")
    }
}
