package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.render.RenderComparison
import com.fenakhay.kwikibot.bot.render.RenderDifference
import com.fenakhay.kwikibot.bot.render.renderReport
import com.fenakhay.kwikibot.bot.render.renderSummary
import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.bot.source.PageSourceSpec
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.TemplateSandbox
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.displayable
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import kotlinx.coroutines.flow.take
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

/**
 * Renders a sample of pages with the wiki's templates and modules and again with changed ones, all of them
 * standing in at once, and reports what changes: categories, Lua errors, Lua time and the HTML.
 *
 * The changed versions are sandbox copies already on the wiki under `--prefix`, and files named by
 * `--module`. One file is tried without saving anything. Several are saved first as copies under
 * `--upload-to`, which needs `--save`, since the wiki can be given the text of only one page per render.
 */
internal class CompareRender(environment: CliEnvironment) : WikiCommand("compare-render", environment) {
    override fun help(context: Context): String = "Show how pages render with changed templates and modules."

    private val prefixes: List<String> by
        option(
                "--prefix",
                help = "Where sandbox copies are, as User:Me/sandbox for User:Me/sandbox/Module:X.",
            )
            .multiple()

    private val modules: List<Pair<String, Path>> by
        option("--module", help = "A page and the file with its new text: Module:links=links.lua.")
            .convert { spec ->
                val title = spec.substringBefore('=').trim()
                val file = spec.substringAfter('=', "").trim()
                if (title.isEmpty() || file.isEmpty()) fail("--module needs PAGE=FILE, not $spec")
                title to Path(file)
            }
            .multiple()

    private val uploadTo: String? by
        option(
            "--upload-to",
            help = "Where to save copies of several --module files. Defaults to your sandbox.",
        )

    private val save: Boolean by
        option("--save", help = "Let several --module files be saved as copies.").flag()

    private val sources: List<String> by
        option(
                "--pages",
                help =
                    "The pages to render, such as transcludes:Module:links. " +
                        "Defaults to those of the first module.",
            )
            .multiple()

    private val limit: Int by
        option("--limit", help = "How many pages to render.").convert { it.toInt() }.default(DEFAULT_LIMIT)

    private val report: Path? by
        option("--report", help = "Where to write the full report: .md, .wiki or .html.").convert { Path(it) }

    override suspend fun run(wiki: Wiki) {
        val files = modules.map { [title, file] -> local(wiki, title) to read(file) }
        if (prefixes.isEmpty() && files.isEmpty()) refuse("name something to try with --prefix or --module")
        val sandbox = sandbox(wiki, files)
        val specs = sources.ifEmpty {
            listOfNotNull(files.firstOrNull()?.first?.let { "transcludes:${wiki.namespaces.format(it)}" })
        }
        if (specs.isEmpty()) refuse("name the pages to render with --pages")
        val pages =
            try {
                PageSourceSpec.parseAll(specs).pages(wiki)
            } catch (e: IllegalArgumentException) {
                refuse(e.message.orEmpty(), e)
            }
        var compared = 0
        val differences = mutableListOf<RenderDifference>()
        RenderComparison(wiki, sandbox).compare(pages.take(limit)).collect {
            compared++
            differences += it
            if (it.broken)
                echo(
                    displayable(
                        "new error on ${wiki.namespaces.format(it.ref.title)}: ${it.errorsAdded.first()}"
                    )
                )
        }
        echo(renderSummary(differences, compared))
        report?.let { file ->
            val format =
                ReportFormat.forFile(file.name)
                    ?: refuse("--report needs a name ending in .md, .wiki or .html")
            writeReplacing(file, renderReport(differences, compared, format, wiki.namespaces))
            echo(displayable("wrote $file"))
        }
        if (differences.any { it.broken }) throw ProgramResult(1)
    }

    private fun local(wiki: Wiki, title: String): Title.Local =
        wiki.parse(title) as? Title.Local ?: refuse("$title is not a page on this wiki")

    private fun read(file: Path): String =
        try {
            SystemFileSystem.source(file).buffered().use { it.readString() }
        } catch (e: IOException) {
            refuse("cannot read $file: ${e.message}", e)
        }

    private suspend fun sandbox(wiki: Wiki, files: List<Pair<Title.Local, String>>): TemplateSandbox {
        if (files.size <= 1) {
            val [title, text] = files.singleOrNull() ?: return TemplateSandbox(prefixes)
            val model = if (title.namespace.id == MODULE_NAMESPACE) RenderComparison.SCRIBUNTO else null
            return TemplateSandbox(prefixes, wiki.ref(title), text, model)
        }
        if (!save) refuse("several --module files are saved as copies first; pass --save to let them be")
        if (wiki.identity.isAnonymous) refuse("log in to save the copies: the wiki sees an anonymous user")
        val prefix = uploadTo ?: "User:${wiki.identity.name}/kwikibot-sandbox"
        val outcomes = RenderComparison.upload(wiki, prefix, files.toMap())
        outcomes.filterIsInstance<EditOutcome.Refused>().firstOrNull()?.let {
            refuse("the wiki would not save a copy under $prefix: ${it.detail}")
        }
        echo(displayable("saved ${files.size} copies under $prefix"))
        return TemplateSandbox(prefixes + prefix)
    }

    private companion object {
        const val DEFAULT_LIMIT = 100
        const val MODULE_NAMESPACE = 828
    }
}
