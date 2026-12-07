---
hide:
  - navigation
---

# ![kwikibot](brand/logo-dark.svg#only-light){ width="220" } ![kwikibot](brand/logo-light.svg#only-dark){ width="220" }

A Kotlin Multiplatform library for MediaWiki bots and tools: read and edit any wiki, parse wikitext
that writes back byte for byte, and run bots that are dry runs until told otherwise. On the JVM,
macOS, Linux, Windows and JavaScript, with an npm package and a command-line tool.

## A first look

Parsing needs no wiki and no network, so this runs as it is. It adds a parameter to one template
and leaves every other byte of the text as it was:

=== "Kotlin"

    ```kotlin
    import com.fenakhay.kwikibot.wikitext.Wikitext

    fun main() {
        val code = Wikitext.parse("Hot rock: {{col|en|lava|magma}}, see [[pumice]].")
        val updated = code.mapTemplates("col") { it.withParameter("title", "volcanic terms") }

        println(updated.serialize())
    }
    ```

=== "TypeScript"

    ```typescript
    import { parse } from "kwikibot";

    const code = parse("Hot rock: {{col|en|lava|magma}}, see [[pumice]].");
    const updated = code.mapTemplates("col", (template) => template.withParameter("title", "volcanic terms"));

    console.log(updated.toString());
    ```

The [quick start](getting-started/quick-start.md) reads a page from a real wiki and saves an edit.

## What it does

- One API on five platforms: the JVM, macOS on Apple Silicon, Linux (x64), Windows (x64) and
  JavaScript, from the same `commonMain` code.
- Pages and listings. Read one page or fifty in a request; edit, move, protect, undo; walk
  categories, backlinks, searches and logs as cold `Flow`s that page only as far as you collect.
- A wikitext parser that reads pages as MediaWiki does. Templates, links, headings and tags are
  found where MediaWiki finds them, edits change only what they touch, and text writes back exactly
  as it was read.
- Bots that save nothing until told to. Saves are conflict-checked and, once set, a stop page and
  `{{nobots}}` are respected; runs keep resumable state, diffs and skip logs.
- More than `api.php`: Wikibase entities, SPARQL, EventStreams, Wikimedia page views, PetScan,
  PagePile and XML dumps, read on every core.
- Tests without a network. `kwikibot-testkit` gives your bot a fake wiki, or replays a session
  recorded against a real one.

[The comparison](reference/comparison.md) sets kwikibot beside pywikibot, mwclient, mwn, m3api and
three wikitext parsers, feature by feature, with parsing speed, memory and start-up.

## Start here

<div class="grid cards" markdown>

-   **[Quick start](getting-started/quick-start.md)**

    Open a wiki, read and parse a page, and save an edit, in Kotlin or TypeScript.

-   **[Installing](getting-started/installing.md)**

    The Gradle coordinates, the npm package and the command-line tool, and the modules to pick
    from.

-   **[Writing a bot](guides/writing-a-bot.md)**

    Command-line bots, bot scripts, guards, long runs and reports.

-   **[API reference](api/)**

    Every package, class and function, from the KDoc.

</div>
