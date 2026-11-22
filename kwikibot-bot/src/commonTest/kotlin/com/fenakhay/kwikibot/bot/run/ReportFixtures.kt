package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title

/** A page of the test wiki called [title], in [namespace]. */
internal fun page(title: String, namespace: Namespace = Namespace.MAIN): PageRef =
    PageRef(WikiId("testwiki"), Title.Local(namespace, title))

/** One of each outcome a report shows, given in no particular order of title. */
internal val REPORTED: List<PageOutcome> =
    listOf(
        PageOutcome.Pending(
            page("Volcano"),
            Edit("lava\nash\n[[Category:Mountains]]", "adding a category"),
            "lava\nash",
        ),
        PageOutcome.Skipped(page("Stromboli"), "no {{old}} left"),
        PageOutcome.Saved(
            page("Etna"),
            RevisionId(123),
            RevisionId(122),
            Edit("smoke\nfire", "fire"),
            "smoke\n",
        ),
        PageOutcome.Unchanged(page("Fuji")),
        PageOutcome.Pending(
            page("Vesuvius"),
            Edit("==Etymology==\nfrom Latin", "etymology", section = "2"),
            "a",
        ),
        PageOutcome.Missing(page("Atlantis")),
        PageOutcome.Refused(page("Krakatoa"), EditOutcome.Protected(page("Krakatoa"), "page is protected")),
        PageOutcome.Failed(page("Pelée"), IllegalStateException("timed out")),
        PageOutcome.NotAttempted(page("Hekla"), StopReason.POLICY),
    )

/** A report in [format] given every outcome in [REPORTED]. */
internal fun reported(format: ReportFormat, maxDiffs: Int = RunReport.DEFAULT_MAX_DIFFS): RunReport =
    RunReport(format, maxDiffs, title = "Trial of VolcanoBot").apply { REPORTED.forEach(::record) }
