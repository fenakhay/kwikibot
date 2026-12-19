package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.Wikitext
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class TableSourceTest {

    private fun source(text: String): TableSource = TableSource(Wikitext.parse(text).nodes, lineStart = true)

    @Test
    fun `a character is where it is written and none comes before the first or after the last`() {
        val source = source("a{{!}}<!--c-->b")

        source.length shouldBe 3
        source.startOf(1) shouldBe 1
        source.endOf(1) shouldBe 6
        source.startOf(2) shouldBe 14
        source.endOf(-1) shouldBe 0
        source.startOf(3) shouldBe 15
    }

    @Test
    fun `a line starts just past the line break before it and the first at the start`() {
        val source = source("ab\ncd")

        source.lineStartOf(0) shouldBe 0
        source.lineStartOf(3) shouldBe 3
        source.lineEnd(0) shouldBe 2
        source.lineEnd(3) shouldBe 5
    }
}
