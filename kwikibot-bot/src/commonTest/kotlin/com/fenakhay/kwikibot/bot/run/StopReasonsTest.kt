package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Which errors end a run, and each reason said in words. */
class StopReasonsTest {

    @Test
    fun `an error every later request would meet names why the run stops`() {
        WikiError.Auth.MissingRight("delete").stopReason() shouldBe StopReason.AUTH
        WikiError.ReadOnly("maintenance").stopReason() shouldBe StopReason.READ_ONLY
        WikiError.Configuration.Unsupported("parse prop", emptyList()).stopReason() shouldBe
            StopReason.CONFIGURATION
        WikiError.Transport.Refused(403, "https://test.example.org/w/api.php", "").stopReason() shouldBe
            StopReason.REFUSED
    }

    @Test
    fun `an error about one page or one answer or a passing failure ends nothing`() {
        WikiError.Api("badvalue", "Bad value.").stopReason() shouldBe null
        WikiError.Page.BadTitle(Title.Invalid("x[", Title.Invalid.Reason.ILLEGAL_CHARACTER))
            .stopReason() shouldBe null
        WikiError.Transport.Timeout("https://test.example.org/w/api.php").stopReason() shouldBe null
        WikiError.Transport.ServerError(503, "https://test.example.org/w/api.php").stopReason() shouldBe null
    }

    @Test
    fun `every stop reason has a label and says itself in words`() {
        StopReason.POLICY_UNREACHABLE.label shouldBe "policy-unreachable"
        StopReason.READ_ONLY.description shouldBe "the wiki went read-only"
        StopReason.entries.map { it.description }.distinct().size shouldBe StopReason.entries.size
    }
}
