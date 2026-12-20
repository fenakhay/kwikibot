package com.fenakhay.kwikibot.bindings.client

import com.fenakhay.kwikibot.bindings.openWiki
import com.fenakhay.kwikibot.client.service.WatchMode
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** An edit given no text of its own, which only adds to what the page says. */
class AppendEditTest {

    @Test
    fun `an edit that only appends sends no text to replace the page with`() = runTest {
        val wiki = RecordingWiki(openWiki())

        wiki.editWithDefaults("Volcano", appendText = "after")

        wiki.calls.only shouldBe
            listOf(
                "edit",
                wiki.ref("Volcano"),
                null,
                "after",
                null,
                "",
                false,
                true,
                null,
                false,
                false,
                emptyList<String>(),
                null,
                null,
                WatchMode.PREFERENCES,
                null,
            )
    }
}
