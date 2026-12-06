package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.wiktionary.Entry
import com.fenakhay.kwikibot.wiktionary.LanguageSection
import com.fenakhay.kwikibot.wiktionary.termPages
import com.fenakhay.polyglossa.Language
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option

/** The commands for English Wiktionary: its languages, its entries, and the pages its terms are on. */
internal class Wiktionary : SuspendingCliktCommand(name = "wikt") {
    override fun help(context: Context): String = "Look up Wiktionary's languages, entries and term pages."

    override suspend fun run(): Unit = Unit
}

/** Shows what English Wiktionary knows of a language, from the copy built into kwikibot, asking no wiki. */
internal class WiktionaryLanguage : SuspendingCliktCommand(name = "lang") {
    override fun help(context: Context): String =
        "Show a language English Wiktionary knows, by its code (ang) or its name (Old English)."

    private val queries: List<String> by
        argument(help = "Codes or names. Words that only name a language together are read as one name.")
            .multiple(required = true)

    override suspend fun run() {
        var missing = false
        val together = queries.joinToString(" ")
        val asked =
            if (queries.size > 1 && queries.any { language(it) == null } && language(together) != null)
                listOf(together)
            else queries
        asked.forEachIndexed { index, query ->
            if (index > 0) echo("")
            val language = language(query)
            if (language == null) {
                echo("no language is called $query", err = true)
                missing = true
            } else {
                echo(describe(language))
            }
        }
        if (missing) throw ProgramResult(1)
    }

    private fun describe(language: Language): String = buildString {
        appendLine("${language.code}  ${language.name}")
        line("type", language.type.name.lowercase().replace('_', '-'))
        line("family", language.family?.let { "${it.code} (${it.name})" })
        line("parent", language.parent?.let { "${it.code} (${it.name})" })
        line("ancestors", language.ancestors.joinToString(", ") { "${it.code} (${it.name})" })
        line("scripts", language.scripts.joinToString(", ") { "${it.code} (${it.name})" })
        line("wikidata", language.wikidata)
        line("aliases", language.aliases.joinToString(", "))
        line("varieties", language.varieties.joinToString(", ") { it.name })
    }
        .trimEnd()

    private fun StringBuilder.line(label: String, value: String?) {
        if (!value.isNullOrEmpty()) appendLine("  ${"$label:".padEnd(LABEL_WIDTH)} $value")
    }

    private companion object {
        const val LABEL_WIDTH = 11
    }
}

/** Shows an entry as its headings lay it out: each language, its parts of speech and its categories. */
internal class WiktionaryEntry(environment: CliEnvironment) : WikiCommand("entry", environment) {
    override fun help(context: Context): String =
        "Show a Wiktionary entry's languages, parts of speech and categories; its definitions with --language."

    private val title: String by argument(help = "Page title.")

    private val only: String? by option("--language", help = "Only this language, by code or name.")

    private val definitions: Boolean by
        option("--definitions", help = "Show the definitions of every language.").flag()

    override suspend fun run(wiki: Wiki) {
        val content = wiki.pages.content(wiki.ref(title)) ?: throw CliktError("no such page: $title")
        val entry = Entry.parse(content.text)
        val wanted = only?.let { language(it) ?: refuse("no language is called $it") }
        val sections = if (wanted == null) entry.languages else listOfNotNull(entry[wanted])
        if (sections.isEmpty())
            refuse(
                if (wanted == null) "$title has no language sections"
                else "$title has no ${wanted.name} section"
            )
        echo(
            displayable(
                sections.joinToString("\n\n") { describe(it, definitions || wanted != null) },
                multiline = true,
            )
        )
    }

    private fun describe(section: LanguageSection, withDefinitions: Boolean): String = buildString {
        append(section.name)
        section.language?.let { append(" (").append(it.code).append(')') }
        appendLine()
        if (section.etymologies.size > 1) appendLine("  ${section.etymologies.size} etymologies")
        for (pos in section.partsOfSpeech) {
            val headwords = pos.headwords.joinToString(" ") { it.serialize() }
            val shown = if (headwords.isEmpty()) "" else "  $headwords"
            appendLine("  ${pos.name}: ${pos.definitions.size} definitions$shown")
            if (withDefinitions)
                pos.definitions.forEach { appendLine("    ${"#".repeat(it.depth)} ${it.text}") }
        }
        val categories = section.categories
        if (categories.isNotEmpty()) appendLine("  categories: ${categories.joinToString(", ")}")
    }
        .trimEnd()
}

/** Shows the page each term of a language is on, as the wiki works it out. */
internal class WiktionaryPage(environment: CliEnvironment) : WikiCommand("page", environment) {
    override fun help(context: Context): String =
        "Show the page each term of a language is on: amō is on amo, *fehu on Reconstruction:Proto-Germanic/fehu."

    private val language: String by argument(help = "The language, by code or name.")

    private val terms: List<String> by
        argument(help = "Terms, as a link writes them.").multiple(required = true)

    override suspend fun run(wiki: Wiki) {
        val of = language(language) ?: refuse("no language is called $language")
        val pages =
            try {
                wiki.termPages(of, terms)
            } catch (e: IllegalArgumentException) {
                refuse(e.message.orEmpty(), e)
            }
        pages.forEach { echo(displayable("${it.term} → ${it.title}")) }
    }
}

/** The language [query] names, by its code or else its name. */
private fun language(query: String): Language? = Language[query.trim()] ?: Language.named(query.trim())
