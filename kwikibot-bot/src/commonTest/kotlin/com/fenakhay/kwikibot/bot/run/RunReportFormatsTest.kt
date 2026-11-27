package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test

/** The whole of a report in each format, from the same outcomes. */
class RunReportFormatsTest {

    @Test
    fun `a wikitext report is the counts then the edits then their diffs then the rest`() {
        reported(ReportFormat.WIKITEXT).text() shouldBe WIKITEXT
    }

    @Test
    fun `a markdown report is the counts then the edits then their diffs then the rest`() {
        reported(ReportFormat.MARKDOWN).text() shouldBe MARKDOWN
    }

    @Test
    fun `an html report is the counts then the edits then their diffs then the rest`() {
        val text = reported(ReportFormat.HTML).text()

        text shouldStartWith "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
        text shouldContain "<title>Trial of VolcanoBot</title>"
        text shouldContain "@media (prefers-color-scheme: dark)"
        text.substringAfter("</head>\n") shouldBe HTML_BODY
    }

    private companion object {
        val WIKITEXT =
            """
            == <nowiki>Trial of VolcanoBot</nowiki> ==
            {| class="wikitable"
            ! Pages handled !! Saved !! Would change !! Skipped !! Refused !! Failed !! Not attempted
            |-
            | 8 || 1 || 2 || 2 || 1 || 1 || 1
            |}

            === Edits ===
            {| class="wikitable sortable"
            ! Page !! Outcome !! Summary !! Revision
            |-
            | [[:Etna|<nowiki>Etna</nowiki>]]
            | saved
            | <nowiki>fire</nowiki>
            | [[Special:Diff/123|123]]
            |-
            | [[:Vesuvius|<nowiki>Vesuvius</nowiki>]]
            | would change
            | <nowiki>etymology</nowiki>
            | —
            |-
            | [[:Volcano|<nowiki>Volcano</nowiki>]]
            | would change
            | <nowiki>adding a category</nowiki>
            | —
            |}

            === Changes ===
            ==== [[:Etna|<nowiki>Etna</nowiki>]] ====
            <syntaxhighlight lang="diff">
            --- old/Etna
            +++ new/Etna
            @@ -1,2 +1,2 @@
             smoke
            -
            +fire
            </syntaxhighlight>
            ==== [[:Vesuvius|<nowiki>Vesuvius</nowiki>]] ====
            <nowiki>The new text of section 2:</nowiki>
            <syntaxhighlight lang="text">
            ==Etymology==
            from Latin
            </syntaxhighlight>
            ==== [[:Volcano|<nowiki>Volcano</nowiki>]] ====
            <syntaxhighlight lang="diff">
            --- old/Volcano
            +++ new/Volcano
            @@ -1,2 +1,3 @@
             lava
             ash
            +[[Category:Mountains]]
            </syntaxhighlight>

            === Skipped ===
            * [[:Atlantis|<nowiki>Atlantis</nowiki>]]: <nowiki>page does not exist</nowiki>
            * [[:Stromboli|<nowiki>Stromboli</nowiki>]]: <nowiki>no {{old}} left</nowiki>

            === Refused ===
            * [[:Krakatoa|<nowiki>Krakatoa</nowiki>]]: <nowiki>page is protected</nowiki>

            === Failed ===
            * [[:Pelée|<nowiki>Pelée</nowiki>]]: <nowiki>timed out</nowiki>
            """
                .trimIndent() + "\n"

        val MARKDOWN =
            """
            # Trial of VolcanoBot

            | Pages handled | Saved | Would change | Skipped | Refused | Failed | Not attempted |
            | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
            | 8 | 1 | 2 | 2 | 1 | 1 | 1 |

            ## Edits

            | Page | Outcome | Summary | Revision |
            | --- | --- | --- | ---: |
            | Etna | saved | fire | 123 |
            | Vesuvius | would change | etymology | — |
            | Volcano | would change | adding a category | — |

            ## Changes

            ### Etna

            ```diff
            --- old/Etna
            +++ new/Etna
            @@ -1,2 +1,2 @@
             smoke
            -
            +fire
            ```

            ### Vesuvius

            The new text of section 2:

            ```
            ==Etymology==
            from Latin
            ```

            ### Volcano

            ```diff
            --- old/Volcano
            +++ new/Volcano
            @@ -1,2 +1,3 @@
             lava
             ash
            +[[Category:Mountains]]
            ```

            ## Skipped

            - Atlantis: page does not exist
            - Stromboli: no {{old}} left

            ## Refused

            - Krakatoa: page is protected

            ## Failed

            - Pelée: timed out
            """
                .trimIndent() + "\n"

        val HTML_BODY =
            """
            <body>
            <h1>Trial of VolcanoBot</h1>
            <table class="counts">
            <tr><th>Pages handled</th><th>Saved</th><th>Would change</th><th>Skipped</th><th>Refused</th><th>Failed</th><th>Not attempted</th></tr>
            <tr><td>8</td><td>1</td><td>2</td><td>2</td><td>1</td><td>1</td><td>1</td></tr>
            </table>
            <h2>Edits</h2>
            <table>
            <tr><th>Page</th><th>Outcome</th><th>Summary</th><th>Revision</th></tr>
            <tr><td>Etna</td><td>saved</td><td>fire</td><td>123</td></tr>
            <tr><td>Vesuvius</td><td>would change</td><td>etymology</td><td>—</td></tr>
            <tr><td>Volcano</td><td>would change</td><td>adding a category</td><td>—</td></tr>
            </table>
            <h2>Changes</h2>
            <h3>Etna</h3>
            <pre class="diff"><span class="file">--- old/Etna</span>
            <span class="file">+++ new/Etna</span>
            <span class="hunk">@@ -1,2 +1,2 @@</span>
            <span class="context"> smoke</span>
            <span class="del">-</span>
            <span class="add">+fire</span></pre>
            <h3>Vesuvius</h3>
            <p>The new text of section 2:</p>
            <pre class="text">==Etymology==
            from Latin</pre>
            <h3>Volcano</h3>
            <pre class="diff"><span class="file">--- old/Volcano</span>
            <span class="file">+++ new/Volcano</span>
            <span class="hunk">@@ -1,2 +1,3 @@</span>
            <span class="context"> lava</span>
            <span class="context"> ash</span>
            <span class="add">+[[Category:Mountains]]</span></pre>
            <h2>Skipped</h2>
            <ul>
            <li>Atlantis: page does not exist</li>
            <li>Stromboli: no {{old}} left</li>
            </ul>
            <h2>Refused</h2>
            <ul>
            <li>Krakatoa: page is protected</li>
            </ul>
            <h2>Failed</h2>
            <ul>
            <li>Pelée: timed out</li>
            </ul>
            </body>
            </html>
            """
                .trimIndent() + "\n"
    }
}
