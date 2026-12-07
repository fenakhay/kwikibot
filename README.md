<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="brand/logo-light.svg">
    <img alt="kwikibot" src="brand/logo-dark.svg" height="48">
  </picture>
</h1>

A Kotlin Multiplatform library for MediaWiki bots and tools: read and edit any wiki, parse wikitext
that writes back byte for byte, and run bots that are dry runs until told otherwise. On the JVM,
macOS, Linux, Windows and JavaScript, with an npm package and a command-line tool.

[![Maven Central](https://img.shields.io/maven-central/v/com.fenakhay.kwikibot/kwikibot)](https://central.sonatype.com/artifact/com.fenakhay.kwikibot/kwikibot)
[![npm](https://img.shields.io/npm/v/kwikibot)](https://www.npmjs.com/package/kwikibot)
[![Kotlin](https://img.shields.io/badge/kotlin-2.5.0--RC2-7F52FF.svg?logo=kotlin)](https://kotlinlang.org)
[![CI](https://github.com/fenakhay/kwikibot/actions/workflows/ci.yml/badge.svg)](https://github.com/fenakhay/kwikibot/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/fenakhay/kwikibot/branch/main/graph/badge.svg)](https://codecov.io/gh/fenakhay/kwikibot)
[![Docs](https://img.shields.io/badge/docs-docs.fenakhay.com%2Fkwikibot-7F52FF.svg)](https://docs.fenakhay.com/kwikibot/)
[![License](https://img.shields.io/badge/license-MPL--2.0-blue.svg)](LICENSE)

- **One API on five platforms.** The JVM, macOS on Apple Silicon, Linux (x64), Windows (x64) and
  JavaScript, from the same `commonMain` code.
- **Pages and listings.** Read one page or fifty in a request; edit, move, protect, undo; walk
  categories, backlinks, searches and logs as cold `Flow`s that page only as far as you collect.
- **A wikitext parser that reads pages as MediaWiki does.** Templates, links, headings and tags
  found where MediaWiki finds them, edits that change only what they touch, and text that writes
  back exactly as it was read.
- **Bots that save nothing until told to.** Conflict-checked saves and, once set, a stop page and
  `{{nobots}}`; resumable state, diffs and skip logs.
- **More than `api.php`.** Wikibase entities, SPARQL, EventStreams, Wikimedia page views, PetScan,
  PagePile and XML dumps, read on every core.
- **Tests without a network.** `kwikibot-testkit` gives your bot a fake wiki, or replays a session
  recorded against a real one.

[The comparison](https://docs.fenakhay.com/kwikibot/reference/comparison/) sets kwikibot beside pywikibot,
mwclient, mwn, m3api and three wikitext parsers, feature by feature, with parsing speed, memory and
start-up.

## Quick start

```kotlin
import com.fenakhay.kwikibot.client.Family
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.wikitext.Wikitext

suspend fun main() {
    val config = WikiConfig(UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"))

    WikiClient(config).use { client ->
        val wiki = client.wiki(LangCode("en"), Family.WIKTIONARY)
        val page = wiki.pages.content(wiki.ref("volcano")) ?: return

        val code = Wikitext.parse(page.text)
        println("${page.ref.title} at revision ${page.revisionId}")
        println("${code.templates().size} templates, ${code.wikilinks().size} links")
        for (template in code.templates("col")) {
            println(template.parameters.drop(1).map { it.value.text.trim() })
        }
    }
}
```

```
volcano at revision 93733515
287 templates, 15 links
[hypervolcano, paleovolcano, pneumonoultramicroscopicsilicovolcanoconiosis, vog, volcanist, …]
```

The user agent is required, and its contact must be somewhere the wiki's operators can reach you:
Wikimedia blocks requests without one. Reading needs no account, and parsing touches no network.

## Installing

kwikibot is on Maven Central. Gradle picks the build for each platform from one set of
coordinates, so a multiplatform project depends on it once, in `commonMain`:

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.fenakhay.kwikibot:kwikibot:1.5.0")
        }
        commonTest.dependencies {
            implementation("com.fenakhay.kwikibot:kwikibot-testkit:1.5.0")
        }
    }
}
```

Maven, npm, Homebrew, Scoop and the Linux packages are on
[the installing page](https://docs.fenakhay.com/kwikibot/getting-started/installing/).

### Modules

`kwikibot` brings in every module but the test kit. Each is also published on its own, for a
program that wants less: a tool that only parses wikitext has no reason to pull in Ktor.

| Module | What it holds |
|---|---|
| `kwikibot` | Everything below except the test kit |
| `kwikibot-model` | Value types with no I/O: `Title`, `Namespace`, `PageRef`, `PageContent`, `Revision`, the sealed `WikiError` and `EditOutcome`, signature timestamps |
| `kwikibot-wikitext` | The wikitext parser and editor, with no dependencies of its own |
| `kwikibot-net` | The HTTP transport: user agent, credentials and login, tokens, throttle, maxlag, retries, response cache |
| `kwikibot-protocol` | Reading `api.php` responses: errors and warnings, site info, `paraminfo`, continuation, page decoding |
| `kwikibot-client` | `WikiClient`, the `Wiki` handle and its services, EventStreams, SPARQL, page views, and XML dumps |
| `kwikibot-wikibase` | Entities, statements and data values |
| `kwikibot-wiktionary` | Wiktionary entries read by their headings, and the entry layout normalizer, with English Wiktionary's languages from [Polyglossa](https://github.com/fenakhay/polyglossa). Not in the umbrella |
| `kwikibot-bot` | `botRun`, `botMain`, page sources and filters, `{{nobots}}`, stop pages, run state, diffs, logs, plural forms, prompts |
| `kwikibot-fleet` | Many bots in one process: `Bot`, `Fleet`, `fleetMain`, shared sessions and a shared stop page, schedules. Not in the umbrella: depend on it to use it |
| `kwikibot-testkit` | `FakeWiki`, `FakePageService`, `MockTransport`, `FailOnDeprecation` and `Cassette`, for testing a bot |
| `kwikibot-scripting` | The `.bot.kts` script definition `kwikibot run` compiles with, on the JVM. Not in the umbrella |

Depend on every module at the same version. Sources and KDoc are published with each artifact, so
the IDE has documentation to show and a debugger has code to step into. On Maven, `kwikibot-js` is
the umbrella's Kotlin/JS artifact, for Kotlin projects; the npm package is separate, see
[Installing](https://docs.fenakhay.com/kwikibot/getting-started/installing/).

## Documentation

The documentation lives at **[docs.fenakhay.com/kwikibot](https://docs.fenakhay.com/kwikibot/)**, with the API
reference for every module, and the `main` branch's at [/dev/](https://docs.fenakhay.com/kwikibot/dev/).

- Getting started: [quick start](https://docs.fenakhay.com/kwikibot/getting-started/quick-start/), [installing](https://docs.fenakhay.com/kwikibot/getting-started/installing/),
  [platforms](https://docs.fenakhay.com/kwikibot/getting-started/platforms/)
- Guides: [opening a wiki](https://docs.fenakhay.com/kwikibot/guides/opening-a-wiki/), [reading and editing](https://docs.fenakhay.com/kwikibot/guides/reading-and-editing/),
  [wikitext](https://docs.fenakhay.com/kwikibot/guides/wikitext/), [writing a bot](https://docs.fenakhay.com/kwikibot/guides/writing-a-bot/),
  [many bots in one process](https://docs.fenakhay.com/kwikibot/guides/many-bots/),
  [Wikibase, SPARQL, streams and dumps](https://docs.fenakhay.com/kwikibot/guides/wikibase-and-data/), [Wiktionary](https://docs.fenakhay.com/kwikibot/guides/wiktionary/),
  [testing a bot](https://docs.fenakhay.com/kwikibot/guides/testing/), [configuration and logging](https://docs.fenakhay.com/kwikibot/guides/configuration/),
  [Wikimedia wikis](https://docs.fenakhay.com/kwikibot/guides/wikimedia/), [Toolforge](https://docs.fenakhay.com/kwikibot/guides/toolforge/),
  [the kwikibot tool](https://docs.fenakhay.com/kwikibot/guides/cli/)
- Reference: [API](https://docs.fenakhay.com/kwikibot/api/), [compatibility](https://docs.fenakhay.com/kwikibot/reference/compatibility/),
  [comparison with other libraries](https://docs.fenakhay.com/kwikibot/reference/comparison/), [changelog](CHANGELOG.md)
- Contributing: [building](https://docs.fenakhay.com/kwikibot/contributing/building/)

## License

MPL-2.0. See [LICENSE](LICENSE).
