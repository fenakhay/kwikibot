package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What a report does with titles, summaries, reasons and diffs that look like markup. */
class RunReportEscapingTest {

    private val hostileSummary = "</nowiki>|}\n{{delete}} ~~~~ <script>alert(\"x\")</script> | `a` *b*"
    private val hostileDiff =
        "</syntaxhighlight>\n</SyntaxHighlight >\n```\n````\n<b>bold</b> & \"quoted\" 'single'"

    private fun hostile(format: ReportFormat, vararg titles: String): String {
        val report = RunReport(format)
        for (title in titles) report.record(PageOutcome.Skipped(page(title), hostileSummary))
        report.record(PageOutcome.Pending(page("Diffed"), Edit(hostileDiff, hostileSummary), "before"))
        report.record(
            PageOutcome.Refused(
                page("Refused|}"),
                EditOutcome.Protected(page("Refused|}"), "<i>locked</i>\n|}"),
            )
        )
        report.record(
            PageOutcome.Saved(page("Saved]]"), RevisionId(9), edit = Edit("x", "summary [[Category:Spam]]"))
        )
        return report.text()
    }

    @Test
    fun `a title MediaWiki could link to is linked through a colon with markup characters as references`() {
        val text =
            hostile(ReportFormat.WIKITEXT, "Category:Volcanoes", "Rock''n''roll", "__NOTOC__", "A&amp;B")

        text shouldContain "* [[:Category:Volcanoes|<nowiki>Category:Volcanoes</nowiki>]]: "
        text shouldContain "* [[:Rock&#39;&#39;n&#39;&#39;roll|<nowiki>Rock''n''roll</nowiki>]]: "
        text shouldContain "* [[:&#95;&#95;NOTOC&#95;&#95;|<nowiki>__NOTOC__</nowiki>]]: "
        text shouldContain "* [[:A&amp;amp;B|<nowiki>A&amp;amp;B</nowiki>]]: "
    }

    @Test
    fun `a title MediaWiki could not link to is shown as plain text alone`() {
        val titles =
            listOf(
                "a|}b" to "<nowiki>a|}b</nowiki>",
                "x]]y" to "<nowiki>x]]y</nowiki>",
                "[[Category:Spam]]" to "<nowiki>[[Category:Spam]]</nowiki>",
                "{{delete}}" to "<nowiki>{{delete}}</nowiki>",
                "Sig ~~~~" to "<nowiki>Sig ~~~~</nowiki>",
                "</nowiki>{{x}}" to "<nowiki>&lt;/nowiki>{{x}}</nowiki>",
                "<nowiki>" to "<nowiki>&lt;nowiki></nowiki>",
                "#Num" to "<nowiki>#Num</nowiki>",
                ":Indent" to "<nowiki>:Indent</nowiki>",
                "50%25" to "<nowiki>50%25</nowiki>",
                "Two\nlines" to "<nowiki>Two lines</nowiki>",
                " " to "<nowiki> </nowiki>",
                "Bad\u007Fbyte" to "<nowiki>Bad byte</nowiki>",
            )
        val text = hostile(ReportFormat.WIKITEXT, *titles.map { it.first }.toTypedArray())

        for ([_, shown] in titles) text shouldContain "* $shown: "
        text shouldContain "| <nowiki>Saved]]</nowiki>\n| saved\n"
        text shouldContain "* <nowiki>Refused|}</nowiki>: <nowiki>&lt;i>locked&lt;/i> |}</nowiki>"
    }

    @Test
    fun `a title that only starts like a list or a heading is linked since it never starts a line`() {
        val text = hostile(ReportFormat.WIKITEXT, "*List", ";Term", "=Heading=")

        text shouldContain "* [[:*List|<nowiki>*List</nowiki>]]: "
        text shouldContain "* [[:;Term|<nowiki>;Term</nowiki>]]: "
        text shouldContain "* [[:=Heading=|<nowiki>=Heading=</nowiki>]]: "
    }

    @Test
    fun `a summary or a reason is one line of plain text that cannot close its nowiki`() {
        val text = hostile(ReportFormat.WIKITEXT)
        val shown =
            "<nowiki>&lt;/nowiki>|} {{delete}} ~~~~ &lt;script>alert(\"x\")&lt;/script> | `a` *b*</nowiki>"

        text shouldContain "| $shown\n"
        text shouldContain "| <nowiki>summary [[Category:Spam]]</nowiki>\n"
    }

    @Test
    fun `a closing syntaxhighlight tag in a diff in any case is broken by a zero-width space`() {
        val text = hostile(ReportFormat.WIKITEXT)

        text shouldContain "+<\u200B/syntaxhighlight>\n+<\u200B/SyntaxHighlight >\n"
        Regex("</syntaxhighlight", RegexOption.IGNORE_CASE).findAll(text).count() shouldBe 2
        text shouldContain "+<b>bold</b> & \"quoted\" 'single'\n</syntaxhighlight>\n"
    }

    @Test
    fun `every line of wikitext outside a diff is one the report wrote`() {
        val text = hostile(ReportFormat.WIKITEXT, "a|}b", "*List", "=Heading=", "Rock''n''roll", "Two\nlines")
        val outside =
            text.replace(Regex("<syntaxhighlight lang=\"diff\">\n[\\s\\S]*?\n</syntaxhighlight>\n"), "")
        val written =
            Regex(
                "^(== .* ==|=== \\w+ ===|==== .* ====|" +
                    "\\{\\| class=\"wikitable( sortable)?\"|\\|[-}]|[!|] .*|\\* .*|)$"
            )

        outside.lines().filterNot { written.matches(it) }.shouldBeEmpty()
        outside.lines().count { it == "|}" } shouldBe 2
        outside.lines().count { it.startsWith("{|") } shouldBe 2
    }

    @Test
    fun `a markdown fence is longer than any run of backticks in the diff`() {
        val text = hostile(ReportFormat.MARKDOWN)

        text shouldContain "\n`````diff\n--- old/Diffed\n"
        text shouldContain "+<b>bold</b> & \"quoted\" 'single'\n`````\n"
        Regex("^`````$", RegexOption.MULTILINE).findAll(text).count() shouldBe 1
    }

    @Test
    fun `a markdown cell or list item escapes every character markdown could read as markup`() {
        val text = hostile(ReportFormat.MARKDOWN, "a|b \\| <c>", "1. Numbered", "# Hash", "@someone \$x\$")
        val summary =
            "\\</nowiki\\>\\|} {{delete}} \\~\\~\\~\\~ \\<script\\>alert\\(\"x\"\\)\\</script\\> \\| \\`a\\` \\*b\\*"

        text shouldContain "- a\\|b \\\\\\| \\<c\\>: $summary\n"
        text shouldContain "- 1\\. Numbered: "
        text shouldContain "- \\# Hash: "
        text shouldContain "- \\@someone \\\$x\\\$: "
        text shouldContain "| Diffed | would change | $summary | — |\n"
        text shouldContain "| Saved\\]\\] | saved | summary \\[\\[Category:Spam\\]\\] | 9 |\n"
        text shouldContain "- Refused\\|}: \\<i\\>locked\\</i\\> \\|}\n"
        text
            .lines()
            .filter { it.startsWith("| Diffed ") || it.startsWith("| Saved") }
            .forEach { row ->
                UNESCAPED_PIPE.findAll(row).count() shouldBe 5
            }
    }

    @Test
    fun `html escapes every piece of text and has no script or anything to fetch`() {
        val title = "<script>alert('t')</script>\"&"
        val text = hostile(ReportFormat.HTML, title)
        val escaped = "&lt;script&gt;alert(&#39;t&#39;)&lt;/script&gt;&quot;&amp;"

        text shouldContain
            "<li>$escaped: &lt;/nowiki&gt;|} {{delete}} ~~~~ &lt;script&gt;alert(&quot;x&quot;)"
        text shouldContain
            "<span class=\"add\">+&lt;b&gt;bold&lt;/b&gt; &amp; &quot;quoted&quot; &#39;single&#39;</span>"
        text shouldContain "<span class=\"add\">+&lt;/syntaxhighlight&gt;</span>"
        text shouldContain "<td>Saved]]</td><td>saved</td><td>summary [[Category:Spam]]</td><td>9</td>"
        text.lowercase() shouldNotContain "<script"
        listOf("src=", "href=", "url(", "@import", "http:", "https:", "<link", "<img").forEach {
            text.lowercase() shouldNotContain it
        }
    }

    @Test
    fun `an html diff colours its lines by what they are and its first two as the files`() {
        val report = RunReport(ReportFormat.HTML)
        report.record(PageOutcome.Pending(page("a"), Edit("keep\n++plus\n@@", "s"), "keep\n--minus\n@@"))

        val text = report.text()

        text shouldContain "<span class=\"file\">--- old/a</span>\n<span class=\"file\">+++ new/a</span>\n"
        text shouldContain
            "<span class=\"hunk\">@@ -1,3 +1,3 @@</span>\n<span class=\"context\"> keep</span>\n"
        text shouldContain "<span class=\"del\">---minus</span>\n<span class=\"add\">+++plus</span>\n"
        text shouldContain "<span class=\"context\"> @@</span></pre>"
    }

    @Test
    fun `the heading is plain text in every format`() {
        val heading = "</nowiki>{{x}} <b> # [y]"

        RunReport(ReportFormat.WIKITEXT, title = heading).text() shouldContain
            "== <nowiki>&lt;/nowiki>{{x}} &lt;b> # [y]</nowiki> ==\n"
        RunReport(ReportFormat.MARKDOWN, title = heading).text() shouldContain
            "# \\</nowiki\\>{{x}} \\<b\\> \\# \\[y\\]\n"
        RunReport(ReportFormat.HTML, title = heading).text() shouldContain
            "<title>&lt;/nowiki&gt;{{x}} &lt;b&gt; # [y]</title>"
    }

    private companion object {
        /** A pipe after no backslash, or after backslashes that only escape each other. */
        val UNESCAPED_PIPE = Regex("(?<!\\\\)(\\\\\\\\)*\\|")
    }
}
