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

[docs/comparison.md](docs/comparison.md) sets kwikibot beside pywikibot, mwclient, mwn, m3api and
three wikitext parsers, feature by feature, with parsing speed, memory and start-up.

## Contents

- [Quick start](#quick-start)
- [Installing](#installing)
- [Platforms](#platforms)
- [Opening a wiki](#opening-a-wiki)
- [Reading and editing](#reading-and-editing)
- [Wikitext](#wikitext)
- [Writing a bot](#writing-a-bot)
- [Wikibase, SPARQL, streams and dumps](#wikibase-sparql-streams-and-dumps)
- [Testing a bot](#testing-a-bot)
- [Configuration and logging](#configuration-and-logging)
- [Running on Wikimedia wikis](#running-on-wikimedia-wikis)
- [Deploying to Toolforge](#deploying-to-toolforge)
- [From JavaScript and TypeScript](#from-javascript-and-typescript)
- [The kwikibot tool](#the-kwikibot-tool)
- [Compatibility](#compatibility)
- [Building](#building)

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

A JVM-only project uses the same coordinates:

```kotlin
dependencies {
    implementation("com.fenakhay.kwikibot:kwikibot:1.5.0")
    testImplementation("com.fenakhay.kwikibot:kwikibot-testkit:1.5.0")
}
```

With a version catalog:

```toml
[versions]
kwikibot = "1.5.0"

[libraries]
kwikibot = { module = "com.fenakhay.kwikibot:kwikibot", version.ref = "kwikibot" }
kwikibot-testkit = { module = "com.fenakhay.kwikibot:kwikibot-testkit", version.ref = "kwikibot" }
```

```kotlin
implementation(libs.kwikibot)
```

<details>
<summary>Maven</summary>

Maven does not read Gradle's metadata, so a Maven project names the JVM artifact, which ends in
`-jvm`:

```xml
<dependency>
  <groupId>com.fenakhay.kwikibot</groupId>
  <artifactId>kwikibot-jvm</artifactId>
  <version>1.5.0</version>
</dependency>
```

</details>

### Requirements

| | Needs |
|---|---|
| Kotlin/JVM project | Kotlin 2.4 or newer, and JDK 21 or newer to run. Gradle resolves `kotlin-stdlib` to 2.5.0-RC2, the version kwikibot is built with |
| Kotlin/Native or Kotlin/JS project | Kotlin 2.5.0-RC2 or newer: Kotlin 2.4 cannot read klibs built by 2.5 |
| npm package | Node 22.3 or newer |
| A wiki | MediaWiki 1.39 or newer, see [Compatibility](#compatibility) |

**On the JVM**, the library needs one more thing from you: it logs through SLF4J and ships no
binding. Without one, SLF4J prints a warning and drops every line, retries and logins included. A
command-line bot adds `runtimeOnly("org.slf4j:slf4j-simple:2.0.20")`. See [Logging](#logging).

On JavaScript, `wiki.signatures()` reads a wiki's time zone, such as `Europe/Paris`, through the
runtime's `Intl`, which Node and browsers ship, so nothing loads a time zone database.
kotlinx-datetime's own `TimeZone.of` knows no named zone there until `@js-joda/timezone` is
loaded, which matters only to code that calls it.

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
the umbrella's Kotlin/JS artifact, for Kotlin projects; the npm package is a separate thing,
[below](#from-javascript-and-typescript).

## Platforms

Every module builds for every platform below, with one API. Where they differ:

| | JVM | macOS, Linux, Windows | Node | Browser |
|---|---|---|---|---|
| HTTP engine | OkHttp | Darwin, Curl, WinHTTP | fetch | fetch |
| Files: `DiskCache`, file uploads and downloads, `BotConfig`, `RunState`, diff and skip logs | ✓ | ✓ | ✓ | – |
| XML dumps (`XmlDump`, `DumpPage`) | ✓ | ✓ | ✓, on worker threads | From bytes, on one thread |
| `botMain`, `TerminalPrompt`, environment variables | ✓ | ✓ | ✓ | – |
| Tested by `./gradlew check` and CI | ✓ | ✓ | ✓ | the npm package, in headless Chrome |

Paths are `kotlinx.io.files.Path`. The file APIs
fail in a browser, which has no filesystem; there, environment variables read as unset and a
prompt reads no answer. On JavaScript only the
request timeout applies, since fetch has no connect or socket timeout, and every request also
carries `Api-User-Agent`, because a browser will not send a page's own `User-Agent`. From a page on
a site other than the wiki's, requests carry `origin=*`, which MediaWiki answers as it would a
logged-out reader. The KDoc of each connection setting says which engines honour it.

## Opening a wiki

```kotlin
val config = WikiConfig(
    userAgent = UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"),
    throttle = Throttle(read = 100.milliseconds, write = 10.seconds),
)

WikiClient(config, Credentials.fromEnvironment()).use { client ->
    val wiktionary = client.wiki(LangCode("en"), Family.WIKTIONARY)
    val wikidata = client.wiki(ApiEndpoint("www.wikidata.org"))
    val yours = client.wiki(ApiEndpoint("wiki.example.org", scriptPath = "/w"))
}
```

A `WikiClient` holds the connections, the login and the pacing, and hands out a `Wiki` for each
site it opens. Opening one logs in if there are credentials and reads the site's namespaces and
settings. `wiki.identity` says who the wiki thinks you are.

`Family` names the Wikimedia projects: Wikipedia, Wiktionary, Wikisource, Wikiquote, Wikibooks,
Wikinews, Wikiversity, Wikivoyage, Commons, Wikidata, Meta, mediawiki.org and test.wikipedia.org.
Any other wiki is an `ApiEndpoint`. When all you have is a URL, `ApiDetector.discover` finds its
`api.php`, which is what `kwikibot detect` does.

### Credentials

| | For | Where it comes from |
|---|---|---|
| `Credentials.BotPassword(account, botName, password)` | Most bots | [Special:BotPasswords](https://www.mediawiki.org/wiki/Manual:Bot_passwords) on the wiki. `account` is the account name alone; kwikibot adds `@botName` itself |
| `Credentials.OAuth2(accessToken)` | A bot that runs as its owner and never asks anyone else to log in | An [owner-only OAuth 2 consumer](https://www.mediawiki.org/wiki/OAuth/Owner-only_consumers), proposed at [Special:OAuthConsumerRegistration](https://meta.wikimedia.org/wiki/Special:OAuthConsumerRegistration/propose/oauth2) on Meta. The token is shown once |
| `Credentials.OAuth1(consumerKey, consumerSecret, accessToken, accessSecret)` | The same, for a tool or consumer that only has OAuth 1.0a | An [owner-only OAuth 1.0a consumer](https://www.mediawiki.org/wiki/OAuth/Owner-only_consumers), proposed at [Special:OAuthConsumerRegistration](https://meta.wikimedia.org/wiki/Special:OAuthConsumerRegistration/propose/oauth1) on Meta. The four values are shown once |
| `Credentials.Anonymous` | Reading | The default |

Give a bot password the grants "High-volume (bot) access" and "Edit existing pages", and whatever
else the bot does, such as creating, moving or uploading. Without the first, even a flagged account
logs in without the `bot` and `apihighlimits` rights: its edits are not marked as a bot's, and a
query names at most 50 pages instead of 500.

An OAuth 2 token goes on every request as a bearer header, and the client keeps the session
cookies the wiki sets and sends them back with it, which Wikimedia asks of owner-only tokens so that
the account's own rate limit applies. Cookies are kept per client, so each account needs a
`WikiClient` of its own.

An OAuth 1.0a consumer needs no login round trip either. Every request is signed with HMAC-SHA1, as
[RFC 5849](https://www.rfc-editor.org/rfc/rfc5849) says, and the signature goes in an
`Authorization: OAuth` header. The signature covers the method, the URL and every query and form
parameter, but not a multipart body, so an upload is signed too. Each attempt at a request gets a
nonce and a timestamp of its own, so a retry is signed afresh. The two secrets only key the signature
and are never sent; a response cache keeps the account apart by a digest of the consumer key and the
access token. The wiki checks the signature against its own `$wgServer` and the path it was asked for,
so a proxy in front of it that rewrites either breaks it.

```kotlin
val credentials = Credentials.OAuth1(
    consumerKey = System.getenv("KWIKIBOT_OAUTH_CONSUMER_KEY"),
    consumerSecret = System.getenv("KWIKIBOT_OAUTH_CONSUMER_SECRET"),
    accessToken = System.getenv("KWIKIBOT_OAUTH_ACCESS_TOKEN"),
    accessSecret = System.getenv("KWIKIBOT_OAUTH_ACCESS_SECRET"),
)
WikiClient(config, credentials).use { client -> client.wiki(endpoint) }
```

Keep secrets out of source and out of shell history. `Credentials.fromEnvironment()` reads
`KWIKIBOT_OAUTH_TOKEN`, or else `KWIKIBOT_OAUTH_CONSUMER_KEY`, `KWIKIBOT_OAUTH_CONSUMER_SECRET`,
`KWIKIBOT_OAUTH_ACCESS_TOKEN` and `KWIKIBOT_OAUTH_ACCESS_SECRET`, or else `KWIKIBOT_ACCOUNT`,
`KWIKIBOT_BOT_NAME` and `KWIKIBOT_PASSWORD`; `KWIKIBOT_ACCOUNT` is the username of either kind of
OAuth. With none of them set it gives `Anonymous`, and with some but not all of a group it fails
rather than guess. An OAuth 2 token and any of the OAuth 1.0a variables set together fail too, since
nothing says which was meant. The message names the variables, never what they hold. That is
for a program that builds its own `WikiClient`; `botMain` and the `kwikibot` tool take the account
from `kwikibot.toml`, which names the variable to read a secret from instead of holding it.

Every request from a logged-in client asserts its account. When the wiki ends the session, the
client logs back in and repeats the request instead of carrying on anonymously, up to
`WikiConfig.relogins` times in ten minutes.

## Reading and editing

```kotlin
val page = wiki.pages.content(wiki.ref("volcano")) ?: return
val updated = Wikitext.parse(page.text)
    .mapTemplates("col") { it.withParameter("title", "terms derived from volcano") }

val outcome = wiki.pages.edit(page.ref) {
    text = updated.serialize()
    summary = "titling the derived terms"
    baseRevision = page.revisionId
}

when (outcome) {
    is EditOutcome.Saved -> println("saved as ${outcome.revision}")
    is EditOutcome.NoChange -> println("already done")
    is EditOutcome.Refused -> println("refused: ${outcome.detail}")
}
```

The diff on the wiki is the parameter that changed and nothing else. `baseRevision` is what lets
the wiki refuse the save if somebody else edited the page since it was read; without it, the later
edit silently wins.

Every refusal a wiki can return is a case of `EditOutcome.Refused` rather than an exception:
`Conflict`, `Protected`, `Filtered`, `RateLimited`, `CaptchaRequired`, `PermissionDenied`,
`PageStateChanged` and `Rejected`, each saying whether trying again could help. Failures that are
not about the edit, such as a wiki that cannot be reached, are a sealed `WikiError`.

`wiki.pages` also moves, deletes, undeletes, protects, rolls back, undoes, purges and watches, and
edits sections: `section = "new"` leaves a message on a talk page. `testActions` asks whether an
edit would be allowed before one is computed, and on a wiki with pending changes,
`wiki.extensions.flagged(refs)` says whether an edit is live or queued.

### Listings

```kotlin
wiki.lists.categoryMembers(wiki.ref("Category:English lemmas"), namespaces = setOf(Namespace.MAIN))
    .take(10)
    .collect { println(it.title) }
```

Category members, backlinks, transclusions, links, search, prefix search, all pages, special
pages, watchlists, contributions, recent changes, logs and page histories are all cold `Flow`s.
They fetch the next batch only when collection asks for it, so `take(10)` costs one request.

`inNamespaces`, `titleMatching`, `subpageDepthAtMost` and `distinctPages` compose on top of any of
them, filtering what arrives, so a narrow filter can page through a whole category before it finds
ten. A listing's own parameters, such as `namespaces` and `startSortKey`, filter on the wiki
instead. `intersect` and `excluding` read their second flow in full before the first.

### Files

```kotlin
val target = wiki.ref("File:Volcano.jpg")
val uploaded = wiki.files.upload(Path("volcano.jpg"), target, comment = "a volcano", text = "== Summary ==")
val fetched = wiki.files.uploadFromUrl("https://photos.example.org/volcano.jpg", target, comment = "a volcano")

for (outcome in listOf(uploaded, fetched)) {
    when (outcome) {
        is UploadOutcome.Uploaded -> println("uploaded as ${outcome.title}")
        is UploadOutcome.Warned ->
            if (!outcome.isDuplicateOnly) outcome.fileKey?.let { wiki.files.publishStashed(it, target) }
        is UploadOutcome.Refused -> println("refused: ${outcome.detail}")
    }
}
```

`upload` sends a large file in chunks, and one whose answer is lost carries on where it stopped.
`uploadFromUrl` has the wiki fetch the file itself, which it does only with `$wgAllowCopyUploads` on,
from a host in `$wgCopyUploadsDomains`, for an account with the `upload_by_url` right; each of those
missing is an error rather than an outcome, since no file would fare differently. Either way a
warning is an outcome: the file waits under its `fileKey`, and `publishStashed` publishes it without
sending it again. `info`, `usage`, `globalUsage`, `duplicatesOf` and `download` read what is there.

### Accounts

```kotlin
val refused = wiki.users.setPreferences(mapOf("userjs-mybot-last-run" to "2026-11-04", "rclimit" to "500"))
val lastRun = wiki.users.preferences()["userjs-mybot-last-run"]
val drift = wiki.meta.serverTime() - Clock.System.now()

when (val sent = wiki.users.email("Example", "Your bot request", "It has been approved.")) {
    is EmailOutcome.Sent -> println("sent")
    is EmailOutcome.Undeliverable -> println("not sent: ${sent.reason}")
}

val global = wiki.extensions.globalUser("Example")
println("${global?.home}: ${global?.editCount} edits")
```

`setPreferences` answers with the preferences the wiki refused, since MediaWiki saves the rest and only
warns about those; `null` puts one back to its default, and `resetPreferences` puts back a whole kind.
`email` sends a real email from the account to a person, so it is paced as a write and wikis rate-limit it.
An account that cannot be emailed is an outcome, and a sender who may not send is an error. `serverTime`
is the wiki's clock, asked for every time. `globalUser` reads a CentralAuth account, or `null` when there is
none, and lists its local accounts only when `MERGED` or `UNATTACHED` is asked for, since an account that has
been around for years has hundreds.

### Knowing what a wiki supports

`wiki.paramInfo` reads the wiki's own description of its API: the limits an account gets, the
values a parameter takes, and which of those are deprecated. That is how a renamed value goes out
under the new name to a wiki that knows it and under the old name to one that does not.
`requireRight`, `requireExtension` and `requireVersion` fail at the start of a run instead of
halfway through. The extension services (GeoData, PageImages, TextExtracts, Linter, Echo, Thanks,
FlaggedRevs, AbuseFilter, PageTriage, ProofreadPage, CentralAuth and the rest) refuse when their
extension is absent. `abuseLog` reads what AbuseFilter's filters caught, by filter, a global one as
`global-12`, by account, page and time: which filter, who, what they tried and what the filter did. What the
account may not see of an entry is `null`, and `AbuseLogProperty.DETAILS`, every variable the filter saw,
needs `abusefilter-log-detail`, which an account without it is told as `WikiError.Auth.MissingRight`.

## Wikitext

```kotlin
val code = Wikitext.parse("==English==\n===Noun===\n{{en-noun}}\n\n{{col|en|vog|tephra}}\n")

code.templates("col").single().value("2")
code.wikilinks()
val english = code.outline().find("English", level = 2)

val edited = code
    .mapTemplates("col") { it.withParameter("4", "lahar") }
    .addCategory("Volcanoes")
edited.serialize()
```

`Wikitext.parse` never fails: no input is rejected, and markup that does not parse, such as an
unclosed template or a stray bracket, stays literal text, which is what MediaWiki renders. Nor
does any input nest too deep: templates, links or tags nested a hundred thousand levels deep parse,
compare and write back like any other page, on every platform and whatever the thread's stack. Nodes
are immutable values, every edit returns a new `Markup`, and every node that was not touched keeps
the exact text it was parsed from.

The parser finds templates, parameters and headings where MediaWiki does, and ends HTML tags where
MediaWiki's paragraphs and lists end them. It is checked against MediaWiki's own parse of 288
fragments, and against 230 real pages from six wikis that must write back byte for byte. Parsing
stays linear in the length of the page, also on the pathological shapes the tests throw at it.

What a wiki is configured with changes how its wikitext reads, so a wiki can say:

```kotlin
val options = wiki.parseOptions()
val rules = wiki.titleRules()
val code = Wikitext.parseExact(page.text, options)

code.templates(listOf("l", "link"), rules)
code.ranges()[code.templates().first()]
```

`parseOptions()` holds the wiki's extension tags and URL schemes, and `titleRules()` its namespace
names, first-letter case and parser functions. With the rules, `templates` finds `{{l}}`,
`{{Template:l}}` and `{{subst:l}}` alike, and treats `{{L}}` as the same template only where the
wiki does, which Wiktionary does not. Without rules, names are compared ignoring the case of their
first letter. `Template.key` is the page a template transcludes, resolved as MediaWiki resolves
it. `parseExact` throws if the tree would not write back as given, for a bot about to save an edit
built on it. `ranges()` says where each node, parameter and attribute sits in the text.
`Wikitext.parse(text)` without options uses the settings of Wikimedia's wikis.

Templates edit themselves: `mapTemplates`, `withParameter` and `withoutParameter`. Extension
functions in `com.fenakhay.kwikibot.wikitext.ops` add section outlines and section editing,
categories and language links, and `replaceText`, which changes prose and leaves templates, link
targets, comments, tag attributes and the contents of tags such as `<pre>` alone unless its
`TextScope` says otherwise. `Isbn` validates ISBNs, `CosmeticChanges` applies named passes with
nothing on by default, and `wiki.signatures()` reads signature timestamps.

What the parser does not do is expand templates. It reads the page as written, so markup that a
template produces, such as a table row or a category, is not in the tree. `wiki.pages.expandText`
and `wiki.renderer` ask the wiki for the expanded or rendered result.

### Tables

```kotlin
val page = Wikitext.parse(text)
val table = page.tables().first()

val heights = table.column("Height").map { it?.text }
val etna = table.rows[1].cells[0]
val renamed = etna.withContent("[[Mount Etna]]")
val longer = renamed.tables().first().withRow("Fuji", "3,776 m")

val written =
    TableBuilder()
        .sortable()
        .caption("Volcanoes")
        .header("Name", "Height")
        .row("Etna", "3,357 m")
        .build()
```

`tables()` reads the `{| … |}` tables of a page as MediaWiki's own table pass does: markup at the
start of a line, `||` and `!!` for further cells, attributes before a cell's first `|`, `{{!}}` as a
pipe, cells over several lines, rows with no `|-`, and tables left open or never opened. A table
nested in a cell is reached from that cell's `tables()`. Each `Cell` has its `content` as `Markup`
and its `text`, and a table its `grid` with `rowspan` and `colspan` laid out, its `headers` and
`column(name)`. The view is worked out over the parsed nodes when asked for, so parsing costs the
same as before. It is checked against MediaWiki's rendering of the corpus's tables, the limits below
aside, and against every table on its real pages.

Every edit, `withContent`, `withAttributes`, `withRow`, `withRowAt`, `withoutRow` and `withColumn`,
returns the whole page with only that part of the table rewritten, every other node the instance it
was, and new rows in the table's own style. Text that would read as table markup, such as `a || b`,
is escaped; what cannot be, and markup that would change the table some other way, is refused with
an `IllegalArgumentException`. `TableBuilder` writes new tables with the same escaping.

A table, row or cell that a template writes, such as `{{table start}}`, is not in the page as
written, and so not among its tables. HTML `<table>` markup is read as tags, not as a table. A
`||` inside bold text or a link is read as part of it, where MediaWiki would split the cell there.

## Writing a bot

```kotlin
val report = wiki.botRun(wiki.stopPage()) {
    source(wiki.lists.transclusions(wiki.ref("Template:old")))

    transform { page ->
        val code = Wikitext.parse(page.text)
        if (code.templates("old").isEmpty()) skip("no {{old}} left")
        Edit(code.mapTemplates("old") { it.copy(name = Markup.of("new")) }.serialize(), "old → new")
    }

    exclusionPolicy = BotPolicy(wiki.identity.name)
    stopPolicy = StopPolicy.page(wiki.pages, wiki.ref("User:MyBot/Stop"))
    onOutcome = { outcome ->
        if (outcome is PageOutcome.Pending) {
            println(Diffs.unified(outcome.before, outcome.edit.text, outcome.ref.title.toString()))
        }
    }
}

println("${report.pending} pages would change, ${report.skipped} skipped")
```

`botRun` reads pages from a source, hands each to the transform, and saves what comes back. It
computes edits without sending them until `dryRun = false`, so a new bot shows you its diffs before
it touches a page. It reads ahead with bounded concurrency and writes one page at a time. Before
saving on a Wikimedia wiki, read [Running on Wikimedia wikis](#running-on-wikimedia-wikis).

The transform returns an `Edit`, or `null` to leave the page alone, which is the normal answer:
most pages a bot looks at need nothing done. `skip(reason)` leaves it alone with a reason, which
`onOutcome` and the skip log receive and the report counts. The transform runs on
`Dispatchers.Default`, several pages at once, so anything it shares needs its own protection. An
exception from it, other than a `WikiError`, ends the run.

A saving run checks the stop policy before it starts and before every save, and fails closed.
`StopPolicy.page` lets the bot go on only while the page says `false`, so create the page with that
text before the first saving run: a missing or empty page stops the bot. A dry run does not read
it. With an `exclusionPolicy`, a page whose `{{bots}}` or `{{nobots}}` excludes the bot is skipped
before the transform runs.

### A command-line bot

```kotlin
fun main(args: Array<String>) = botMain(args) {
    val report = wiki.botRun(options.stopPolicy(wiki)) {
        options.applyTo(this, wiki)
        config.applyTo(this)
        source(PageSourceSpec.parseAll(arguments).pages(wiki))
        transform { page -> Edit(page.text.replace("{{old", "{{new"), "old → new") }
        exclusionPolicy = BotPolicy(wiki.identity.name)
        onOutcome = options.runLog(wiki)::record
    }
    if (report.clean && !report.stopped) 0 else 1
}
```

```bash
oldtonew transcludes:Template:old --diff-log diffs.log --skip-log skips.jsonl
oldtonew transcludes:Template:old --save --limit 20 --stop-page User:MyBot/Stop
```

`botMain` needs a `kwikibot.toml`, and logs in as the account its `[login]` or `[oauth]` names,
also for a dry run, unless `botMain(args, anonymous = true)` allows reading without one. With this
file, the bot password is read from `KWIKIBOT_PASSWORD`:

```toml
[bot]
name = "MyBot"
contact = "https://en.wiktionary.org/wiki/User:MyBot"

[wiki]
lang = "en"
family = "wiktionary"

[login]
account = "MyBot"
botName = "oldtonew"
```

It reads the common flags (`--save`, `--limit`, `--stop-page`, `--diff-log`, `--skip-log`,
`--state`, `--resume`, `--retry-failures`, `--state-version`, `--trial`, `--report`, `--ask`,
`--read-delay`, `--write-delay` and the rest) and hands everything
else to the bot as `arguments`, unchecked, so a mistyped flag reaches the bot rather than an error.
Page sources are the bot's to read: `PageSourceSpec.parseAll` takes `cat:English lemmas`,
`transcludes:Template:old`, `page:volcano`, `search:…`, `file:titles.txt` and the rest, and
`options.runLog(wiki)` writes the diff and skip logs the flags name. `botMain` refuses `--save`
unless the account is in the bot group or `--trial` says the run is a trial, says on standard error
which account it runs as, and exits with the status the block returns. When the bot cannot start,
the reason is one line on standard error and the status is 1, or 2 for a common flag with a missing
or bad value.

There is no command base class to subclass, because how a program starts is the program's own
business. `botMain` is one way to assemble the pieces; `CommonOptions.parse`, `PageSourceSpec`,
`RunLog`, `Progress` and `reportTo` are there for a bot that wants its own. The
[example bot](examples/compounds-not-linked) runs on en.wiktionary and assembles its run itself,
without `botMain`, in one file.

### A bot script

A one-off bot needs no Gradle project. `kwikibot init-script` writes `bot.bot.kts`, and
`kwikibot run` runs it:

```kotlin
bot {
    val report =
        wiki.botRun(options.stopPolicy(wiki)) {
            options.applyTo(this, wiki)
            source(flowOf(wiki.ref("User:${wiki.identity.name}/sandbox")))
            transform { page -> Edit(page.text + "\nHello from kwikibot.", "Saying hello") }
        }
    println(report)
    0
}
```

```bash
kwikibot run bot.bot.kts --contact https://en.wiktionary.org/wiki/User:MyBot
```

`bot { }` is `botMain`: it reads the common flags and `kwikibot.toml`, logs in, and exits with the
status the block returns. Everything after the script on the command line goes to it. The run builder,
page sources, fixes, the wikitext API, the client, the model and `kotlinx.coroutines.flow` are already
imported; anything else comes from Maven with `@file:DependsOn("group:artifact:version")`, and from
another repository with `@file:Repository("url")`.

`kwikibot run` needs a JDK and the [`kotlin`](https://kotlinlang.org/docs/command-line.html) tool, no
older than the Kotlin kwikibot is built with. It takes `KOTLIN_HOME`'s `kotlin`, then the one on
`PATH`, or the one `--kotlin` names. The tool fetches `com.fenakhay.kwikibot:kwikibot-scripting` of the
same version as `kwikibot`, which compiles the script; `--scripting-version` and `--repository` fetch
another. IntelliJ IDEA completes a `.bot.kts` file once `kwikibot-scripting` is on a project's
classpath.

A script is compiled once and kept as a jar in `~/.cache/kwikibot/scripts` (`XDG_CACHE_HOME`, or
`LOCALAPPDATA` on Windows), so running it again starts at once; it is compiled afresh when its text,
its dependencies, kwikibot or Kotlin change. `KWIKIBOT_SCRIPT_CACHE` names another directory, or
`none` to turn the cache off. A cache other users can write to is not used.

`--save --ask` shows each edit's diff and asks before saving it: `y` saves, `n` skips the page, `a`
saves it and the rest without asking, and `q` stops the run, as does closing standard input. In code,
`review = AskEachEdit(namespaces = wiki.namespaces)::review` does the same, and `review` can be any
`suspend (PageContent, Edit) -> EditDecision`.

#### Bundled scripts

The common jobs come ready to run by name, and `kwikibot scripts` lists them. Each reads its pages
from [page sources](#a-command-line-bot) such as `cat:Name`, `transcludes:Template:Name` or
`special:DoubleRedirects`, and saves only with `--save`, like any bot:

| Script | What it does |
| --- | --- |
| `replace --from TEXT --to TEXT [--regex]` | Replaces text in prose, leaving comments, templates and links alone |
| `category --add NAME`, `--remove NAME`, `--move FROM --to TO` | Adds, removes or moves a category |
| `template --rename NAME --to NAME`, `--remove NAME` | Renames or removes a template's calls |
| `redirects` | Fixes double redirects, from Special:DoubleRedirects by default |
| `addtext --text TEXT [--top] [--unless REGEX]` | Adds text to the end or the start of pages |
| `wiktionary-layout [--rules …]` | Lays Wiktionary entries out as WT:ELE says |
| `touch` | Purges pages and updates their links |
| `unlink --target TITLE` | Removes the links to a page, leaving the words they showed |
| `cosmetic` | Makes the safe cosmetic changes, as minor edits |
| `listpages` | Lists the pages a source names, without logging in |

```bash
kwikibot run category --move "Old name" --to "New name" --contact https://en.wiktionary.org/wiki/User:MyBot --save
```

Where no source is named, the scripts that can take their pages from what they change do so: the
category moved out of, the template renamed, the page unlinked. `kwikibot init-script --from replace`
writes one out to change. A script's own arguments are read with `ScriptArguments`, and
`sweep(pages) { transform { … } }` runs the rest as `botRun` does, with the common flags applied.

#### The shell

`kwikibot shell` runs Kotlin a line at a time against the wiki in `kwikibot.toml`, logged in as a
bot is, or anonymously with `--anonymous`. It needs the same JDK and `kotlin` tool as `kwikibot run`.

```text
$ kwikibot shell --contact https://en.wiktionary.org/wiki/User:MyBot
kwikibot> text("volcano").lines().first()
res0: String = "==English=="
kwikibot> val code = parse(text("volcano"))
kwikibot> code.templates().map { it.title }.distinct().size
res1: Int = 43
kwikibot> list("cat:English lemmas", 3)
res2: List<PageRef> = [-ability, -able, -ac]
kwikibot> await { users.contributions("MyBot").first().timestamp }
res3: Instant = 2026-12-03T21:58:02Z
```

`wiki`, `options` and `config` are in scope, with `page`, `text`, `parse`, `ref`, `list` and `diff`,
and `await { }` for anything that suspends; `:help` lists them and the commands, `:paste`, `:load`,
`:imports`, `:trace` and `:quit`. A line with an open bracket or string goes on to the next.

The shell is read-only: a request that would change the wiki is refused before it is sent. With
`--save`, each one is shown, with its title, summary and size, and sent only once you answer `y`.
Values are shown with their control characters escaped, so text from a wiki cannot drive the
terminal. There is no line history yet.

### Guards, and undoing a run

Guards are checks an edit must pass before it is saved. None is on unless asked for:

- in code, `guards = EditGuards.ALL`, or `EditGuards(shrink = 0.2, categories = true)`;
- on the command line, `--guard all`, or `--guard shrink=0.2,blanking,categories,balance`;
- in `kwikibot.toml`, `guards = "all"` under `[run]`, which a guard set by the flags or the code overrides.

`shrink` stops an edit that takes away more than a share of the page, 30% unless told, `blanking` one
that empties it, `categories` one that takes it out of a category, and `balance` one that leaves `{{`,
`[[` or `{|` unclosed. A page a guard stops fails with `GuardTripped`, so it is in the report and
`--retry-failures` comes back to it; a dry run checks too.

A run given `--state` records each edit it saves, and `kwikibot undo-run --state DIR` puts them back with
the wiki's undo, newest first. It is a dry run without `--save`. A page somebody edited since is left
alone unless `--merge` says to try, and a page the run created is listed for deleting by hand. In code,
`wiki.undoRun(state, save = true)` does the same and returns an `UndoReport`.

### Trying template and module changes

`kwikibot compare-render` renders a sample of pages with the wiki's templates and modules, and again
with changed ones, and says what changes: new Lua errors first, then categories, Lua time and a diff of
the HTML. Every changed module stands in at once, so modules that `require` each other are tried
together. It needs the TemplateSandbox extension, which Wikimedia wikis have.

```bash
kwikibot compare-render --prefix User:Me/sandbox --pages transcludes:Module:links --limit 200 --report render.md
kwikibot compare-render --module Module:links=links.lua --limit 50
kwikibot compare-render --module Module:links=links.lua --module Module:languages=languages.lua --save
```

Copies saved under `--prefix`, as `User:Me/sandbox/Module:links`, stand in for `Module:links`. One
`--module` file is tried without saving anything; several are first saved as copies under
`--upload-to`, by default `User:<you>/kwikibot-sandbox`, which needs `--save`. Both renders parse each
page's current wikitext fresh, so the parser cache cannot pass off stale output as a change. The exit
status is 1 when any page gets a new error. In code, `RenderComparison(wiki, sandbox)` and
`renderReport` do the same.

### Wiktionary entries

`kwikibot-wiktionary` reads an entry by its headings. It takes English Wiktionary's languages, families
and scripts from [Polyglossa](https://github.com/fenakhay/polyglossa), which it brings along. It is not
part of the `kwikibot` umbrella, so a bot that wants it adds it:

```kotlin
dependencies {
    implementation("com.fenakhay.kwikibot:kwikibot-wiktionary:1.6.0")
}
```

Bot scripts have both already, imported with the rest.

```kotlin
val english = Language.of("en")
english.family?.name                          // "Anglic"
english.ancestors.map { it.name }             // [Early Modern English]
Language.named("Old English")?.code           // "ang"
Language["xx"]                                // null: no such language
"ang" in Language                             // true
LanguageFamily.of("ine").protoLanguage?.name  // "Proto-Indo-European"
english.scripts.first().name                  // "Latin"
Script.named("Arabic")?.direction             // RIGHT_TO_LEFT
Script.of("Deva").nameFor(Language.of("mr"))  // "Balbodh"
Language.of("de").varieties.map { it.name }   // [Alsatian German, American German, …]

val entry = Entry.parse(page.text)
for (pos in entry[english]?.partsOfSpeech.orEmpty()) {
    println("${pos.name}: ${pos.headwords.map { it.title }} ${pos.definitions.size} definitions")
}
```

`Language`, `LanguageFamily` and `Script` are Polyglossa's, built into it from what `Module:JSON data`
exports, so nothing is asked of the wiki. Polyglossa releases a new version whenever Wiktionary's data
changes, named for the day of the export; a newer one can replace the one kwikibot brings.

`EntryNormalizer.ELE` lays an entry out as
[WT:ELE](https://en.wiktionary.org/wiki/Wiktionary:Entry_layout) says: known headings in their own case,
no `----` between language sections, Translingual and English first and the other languages by name, and
the headings before and after the definitions in the layout's order. A page already laid out right comes
back as it was. Each rule is a `LayoutPass` of its own, and the bundled script runs them:

```bash
kwikibot run wiktionary-layout cat:English lemmas --limit 50 --guard all
kwikibot run wiktionary-layout --rules headings,separators transcludes:Template:en-noun --save
```

An entry is also edited where the layout puts things, and written back with every other byte as it was.
`withLanguage` adds a language section in the layout's order, `withSection` a heading before, among or
after the parts of speech (under a numbered etymology when there are several), and a part of speech takes
`withDefinition` and sections of its own, such as `Synonyms` or `Translations`:

```kotlin
val french = Language.of("fr")
val edited =
    Entry.parse(page.text).withLanguage(french).edit(french) { section ->
        section
            .withSection("Etymology", "{{inh+|fr|la|cattus}}.")
            .withSection("Noun", "{{fr-noun|m}}\n\n# [[cat]]")
            .withCategories(topic(french, "Cats"))
    }
Edit(edited.serialize(), "Add French", minor = false)
```

Categories are named as Wiktionary's own templates name them. `cln(french, "nouns")` is `{{cln|fr|nouns}}`
for `Category:French nouns`, `topic(french, "Food")` is `{{C|fr|Food}}` for `Category:fr:Food`, and
`categorize(french, "…")` is `{{cat}}`, with the name as it is; an etymology-only language is named by its
full language, as `Module:utilities/templates` does. `LanguageSection.categorizations` reads those templates
back, under any of their names (`{{topics}}`, `{{catlangname}}`…), and `categories` lists what a section
puts the page in by name. `withCategories` adds names to a template of the same kind already there, or a
line of its own at the end of the section.

`TermPage` is the page a term is on, as `Module:links` works it out for `{{l}}`: `*fehu` of Proto-Germanic
is on `Reconstruction:Proto-Germanic/fehu`, a term of an appendix-constructed language in the Appendix
namespace, and an unattested language's term without a `*` is refused. `TermPage.parse` reads a title
back into its language and term. Wiktionary also strips each language's diacritics from a page title by
rules only its modules run, so `wiki.termPages(language, terms)` asks the wiki, many terms to a request:

```kotlin
wiki.termPages(Language.of("la"), listOf("amō", "amāre")).map { it.title }  // [amo, amare]
TermPage.of(Language.of("gem-pro"), "*fehu").title  // Reconstruction:Proto-Germanic/fehu
```

`kwikibot wikt` does the same from a shell. `lang` looks a language up by code or name without asking a
wiki, `entry` shows an entry's languages, parts of speech, definitions and categories, and `page` where
terms are:

```bash
kwikibot wikt lang Old English
kwikibot wikt entry chat --language fr
kwikibot wikt page la amō amāre
```

#### Inline modifiers

Many templates take a term's gloss, transliteration or qualifiers inside the term itself, as
[inline modifiers](https://en.wiktionary.org/wiki/Wiktionary:Inline_modifiers): `Изабе́лла<tr:Izabɛ́lla><t:Isabelle>`.
`InlineModifiers.parse` reads a value a bot picks, cut at commas as Wiktionary cuts them when asked, and writes
it back byte for byte. It knows nothing of which template or parameter takes modifiers, or which prefixes one
allows; those are the bot's to say.

```kotlin
val value = InlineModifiers.parse(template.parameter("2")!!.value, Split.COMMA)
value[0].termText  // Изабе́лла
value[0].gloss     // Isabelle: <t:…>, or <gloss:…>
value[0].with("t", "Isabel").plus("q", "rare").serialize()  // Изабе́лла<tr:Izabɛ́lla><t:Isabel><q:rare>
```

It reads the wikitext as the wiki's parser does, so a template, a link, a comment or an HTML tag in a value is
one piece: `[[a,b]]` and `{{m|x|a,b}}` hold no separator, and `<sup>` is no modifier. `<<name:…>>` inside a
modifier is a sub-modifier, and `labels`, `references`, `genders` and the other standard prefixes are read on
request. Where Wiktionary would read the value otherwise, the bot is told: `ignoredByWiktionary` says why a value
with HTML at its top has no modifiers on the wiki, and `problems` lists, with the position of each, the text
Wiktionary refuses, such as words between two modifiers. `check(ModifierSpec.LINK + ModifierSpec.Q)` adds
prefixes a template does not take, built from the groups of `Module:parameter utilities`.

A template's items are read with their numbered parameters too, `t2=` for the second item's gloss, and moved
between the two forms, leaving alone any item where that would be ambiguous:

```kotlin
template.items(first = 2, prefixes = setOf("t", "tr")).map { it.effective("t") }
template.withModifiersInline(first = 2, prefixes = setOf("t", "tr")).template  // {{syn|en|a<tr:y>|b<t:x>}}
```

`TermPrefix.of("la:cattus")` reads a term's language prefix, or a `w:` or `s:` one, as templates that take them
do.

### Long runs

A run can last hours, and the client and `botRun` are built for that:

- Replication lag, `429`, `readonly` and database errors are retried with backoff, waiting as long
  as the wiki's `Retry-After` asks when it asks for longer. Retries are logged at `INFO`, and
  `WikiConfig.listener` hears every retry, every pause the wiki asks for and every re-login.
- A run that saves reads its pages and its stop page past any response cache. Each save carries the
  revision it was computed from and `nocreate`. If someone edited the page in the meantime, the
  wiki merges the two edits or, when it cannot, refuses the save. It also refuses a save to a page
  deleted since it was read.
- `state = RunState(dir)` records each finished page, the revision it was decided on and each save
  as they happen. `resume = true` carries on from there. The record assumes the same transform, so
  after changing the bot, resume into a fresh directory; one directory belongs to one wiki.
- One directory belongs to one wiki: its `state.json` names the wiki the first run into it was on,
  and a run on another throws `IllegalArgumentException` naming both before it reads a page. A
  directory from an older release has no `state.json` and is taken over as it is.
- `RunState(dir, version)`, or `stateVersion` on the run, ties the record to a version of the bot.
  When the version changes, the old files move to `previous-<old version>-<n>` inside the directory,
  never deleted, and the run starts from nothing.
- Pages that failed or were refused go to `failures.tsv` with why, and drop off it once they finish.
  `retryFailures = true` works through only those, from `state.failedPages()`, so it needs no source
  and does not read the one the bot sets. `BotReport.resumed` counts the pages a resumed run left out
  as done; `toString()` and `Progress.finish(report)` show it.

```kotlin
val progress = Progress(total = null)
RunState(Path("state"), version = "2").use { state ->
    val report =
        wiki.botRun(wiki.stopPage()) {
            source(pages)
            transform { fix(it) }
            dryRun = false
            this.state = state
            resume = true
            onFinished = progress::finish
        }
    println(report)
    wiki.botRun(wiki.stopPage()) {
        transform { fix(it) }
        dryRun = false
        this.state = state
        retryFailures = true
    }
}
```
- A run that reads far more than it edits sets `readBatch = 50`, one request for fifty pages
  instead of one each.
- `RunLog` writes unified diffs and JSON Lines skip records, and `Progress` keeps the rate, the time
  left and what the run would change (or has saved) on one line that fits the terminal.

### Edit preview reports

A bot-approval request asks to see what the bot would do before it saves. `RunReport` turns a run into a
report people can read: the run's counts, a table of the pages edited or to be edited with their summaries,
a unified diff for each of them, and the pages left alone, refused and failed with why. It is written in
wikitext to save on the request's page, in Markdown for an issue, or as one HTML file to open in a browser.

```kotlin
val report = RunReport(ReportFormat.WIKITEXT, maxDiffs = 50, title = "Trial run of MyBot")
wiki.botRun(wiki.stopPage()) {
    source(pages)
    transform { fix(it) }
    onOutcome = reportTo(options.runLog(wiki)::record, report::record)
    onFinished = report::finish
}
report.write(Path("trial.wiki"))
```

```bash
oldtonew transcludes:Template:old --limit 50 --report trial.wiki
oldtonew transcludes:Template:old --limit 50 --report trial.log --report-format markdown
```

- Pages are in the order of their titles, not the order they finished in, so two runs over the same pages
  give the same report. The first `maxDiffs` titles with a change get a diff, and the rest are listed by
  title. A section edit is shown as the new text of its section, since that is all it carries.
- A saved page links to `[[Special:Diff/<revision>]]` in wikitext; Markdown and HTML show the revision
  number.
- Titles, summaries and reasons are plain text in every format. In wikitext, a title is a link through a
  leading colon, so a category is linked rather than joined, and is shown through `<nowiki>`; a title
  MediaWiki could not link to is only shown. Diffs are in `<syntaxhighlight lang="diff">`, which needs the
  SyntaxHighlight extension, and a closing tag inside one is broken by a zero-width space. Markdown fences
  are longer than any run of backticks in the diff. HTML is escaped throughout, has its styles inside it and
  a dark mode, and fetches and runs nothing.
- `--report FILE` writes one for any bot whose run takes `options.applyTo(this, wiki)`, when the run
  finishes, beside the bot's own `onOutcome` and `onFinished`. The format is taken from the extension,
  `.wiki` or `.txt`, `.md`, `.html` or `.htm`, or from `--report-format`.

A report is never posted. Saving it on the wiki is the bot's own edit, made like any other.

### Metrics

A `Metrics` registry counts what a bot does, for a dashboard to read. `snapshot()` is for code, and
`prometheusText()` is the Prometheus text format, for whatever HTTP server the bot already has; kwikibot
serves none.

```kotlin
val metrics = Metrics()
val config = WikiConfig(userAgent, listener = MetricsListener(metrics))

wiki.botRun(wiki.stopPage()) {
    onOutcome = metrics.outcomes()
    onFinished = metrics.finished()
}
metrics.observe(fleet, scope)
```

| Metric | Labels | Counted by |
|--------|--------|------------|
| `kwikibot_requests_total` | `action`, `kind` | `MetricsListener` |
| `kwikibot_request_seconds`, a histogram | | `MetricsListener` |
| `kwikibot_retries_total` | `reason` | `MetricsListener` |
| `kwikibot_wait_seconds_total` | `why`: `lag`, `rate-limit`, `backoff`, `penalty` | `MetricsListener` |
| `kwikibot_relogins_total`, `kwikibot_cache_hits_total` | | `MetricsListener` |
| `kwikibot_failures_total` | `error` | `MetricsListener` |
| `kwikibot_pages_total` | `outcome` | `outcomes()`, and `finished()` for `resumed` |
| `kwikibot_edits_total` | | `outcomes()` |
| `kwikibot_run_stops_total` | `reason` | `finished()`, a run stopped before it read anything included |
| `kwikibot_runs_total` | `bot`, `status` | `observe(fleet, scope)` |
| `kwikibot_runs_running`, a gauge | `bot` | `observe(fleet, scope)` |

Every label comes from a small fixed set, never a title or a user, so the number of series stays fixed.
`count`, `gauge`, `adjust` and `observe` record a bot's own metrics into the same registry.

## Many bots in one process

`kwikibot-fleet` is for a project with several bots. Each implements one interface, and a fleet runs them in
lanes: at the same time as each other, one at a time within a bot, with a failure staying in its run.

```kotlin
class OldTemplateBot : Bot {
    override val id = "oldtemplate"
    override val description = "Takes {{old}} off the pages that use it."
    override val schedule = Schedule.cron("0 3 * * *", "Europe/Berlin")

    override suspend fun run(context: RunContext) {
        val wiki = context.wiki
        wiki.botRun(context.stopPolicy) {
            context.options.applyTo(this, wiki)
            source(wiki.lists.transclusions(wiki.ref("Template:old")))
            transform { page -> Edit(page.text.replace("{{old}}", ""), "removing {{old}}") }
            maxEdits = 500
            onOutcome = context.outcomes
        }
    }
}

fun main(args: Array<String>) = fleetMain(args, listOf(OldTemplateBot(), NewsletterBot()))
```

That program takes `list`, `run <bot>`, `run --all` and `serve`, which keeps running the bots with a
schedule, along with the common flags and `kwikibot.toml`. `--all` means every bot only straight after
`run`; after a bot's name it is that bot's own argument. Bots on one account share one login and one
budget: a second login over a bot password session is an error, and requests are paced per account, so
different accounts do not hold each other back. A bot naming an `account` logs in only with the
credentials under `KWIKIBOT_<ACCOUNT>_`, `OAUTH_TOKEN`, the four `OAUTH_CONSUMER_KEY`, `OAUTH_CONSUMER_SECRET`,
`OAUTH_ACCESS_TOKEN` and `OAUTH_ACCESS_SECRET`, or `ACCOUNT`, `BOT_NAME` and `PASSWORD`, and its
run fails if they are not there, or if it is told to save as an account outside the bot group without
`--trial`. They all answer to one stop page, read once a minute however many there are, and a run can
`ask` a person a question while the other lanes go on, with one question on screen at a time.

| Exit status | When |
|-------------|------|
| 0 | `list`, or every run ended `DONE` and none stopped early |
| 1 | A run ended `FAILED`, `CANCELLED` or `DECLINED`, or stopped early, each with a line saying why; or the bot could not start |
| 2 | A bad command line |

`Fleet` is the host underneath, for embedding: `start`, `cancel`, `runs` and `events`, knowing nothing
of terminals or storage, so a dashboard or a store of past runs can sit on top. Nothing is kept once the
process ends. A bot's tests need no fleet: `bot.run(RecordingContext(FakeWiki(pages)))` writes down what
it said.

## Wikibase, SPARQL, streams and dumps

```kotlin
val wikidata = client.wiki(ApiEndpoint("www.wikidata.org"))
val douglasAdams = wikidata.wikibase().entity(EntityId("Q42")) ?: return

println(douglasAdams.label("en"))
val instanceOf = douglasAdams.best(EntityId("P31"))?.value
if (instanceOf is DataValue.EntityRef) println(instanceOf.id)
```

Items, properties, lexemes and MediaInfo arrive as a sealed `Entity`, with statements that keep
`novalue` and `somevalue` distinct. A data value survives a round trip even when its type is one
this library has never heard of, so an edit preserves what it did not touch.

Lexemes are written as well as read:

```kotlin
val repository = wikidata.wikibase()
val word = repository.create(EntityId.Kind.LEXEME) {
    lemmas = mapOf("en" to "volcano")
    lexemeLanguage = EntityId("Q1860")
    lexicalCategory = EntityId("Q1084")
}
val plural = repository.addForm(word.id, mapOf("en" to "volcanoes"), listOf(EntityId("Q146786")))
val sense = repository.addSense(word.id, mapOf("en" to "a vent in a planet's crust"), baseRevision = plural.revision)
repository.setStatement(sense.sense.id, statement, baseRevision = sense.revision)
```

`editForm` and `editSense` set and remove representations and glosses by language, and `removeForm` and
`removeSense` answer the lexeme's new revision. Each write takes the revision it was computed from, so a
conflicting edit is refused as `editconflict` rather than overwritten; WikibaseLexeme takes no summary for
them and writes its own. A blank lemma, representation or gloss is refused before it is sent, as are lexeme
parts on an item and a new lexeme without all three. A wiki without WikibaseLexeme raises
`WikiError.Configuration.MissingExtension`. A statement on a form or a sense goes through `setStatement` with
the form's or sense's id, and a new one is given an id of its own, which `wbsetclaim` requires.

Constraint violations are read through WikibaseQualityConstraints, by entity or by statement:

```kotlin
val found = repository.checkConstraints(listOf(EntityId("Q42")))
for (result in found.getValue(EntityId("Q42"))) {
    println("${result.statementId} ${result.snakProperty} ${result.status}: ${result.message}")
}
val allStatuses = ConstraintStatus.entries.toSet() - ConstraintStatus.UNKNOWN
val statementId = found.getValue(EntityId("Q42")).first().statementId
val everything = repository.checkStatementConstraints(listOf(statementId), allStatuses)
```

Each `ConstraintResult` says which statement and which of its snaks was checked, the main snak, a qualifier
or a reference, the constraint, and the message as plain text. By default only what is wrong is reported:
violations, warnings, suggestions and constraints with broken parameters. The repository checks only what it
has saved, so a bot checks after it saves, or checks existing data; the answer never comes from a response
cache. A wiki without the extension raises `WikiError.Configuration.MissingExtension`.

```kotlin
WikiHttpClient.create().use { http ->
    val sparql = SparqlClient(http, config.userAgent)
    val volcanoes = sparql.entityIds("SELECT ?item WHERE { ?item wdt:P31 wd:Q8072 } LIMIT 10")

    EventStreams(http, config.userAgent).recentChanges()
        .filter { it.wiki == "enwiktionary" }
        .take(5)
        .collect { println(it.title) }
}
```

SPARQL runs against the Wikidata Query Service or any other endpoint; Commons' needs an OAuth
token, given as `SparqlAuth.wcqs(token)`. Each event carries an `offset`, and passed back as
`since`, it lets a listener that restarts carry on where it stopped. PetScan and PagePile are page
sources, for the working lists editors assemble by hand. `XmlDump` streams a dump, plain,
gzip or bzip2, as a `Sequence` of pages on one thread, as a `Flow` in the dump's order on every core,
or fastest of all through `scan`, which hands out pages in no order:

```kotlin
XmlDump.pages(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0))
    .filter { "{{col|" in it.text }
    .forEach { println(it.title) }

XmlDump.scan(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0)) { page ->
    if ("{{col|" in page.text) matches.add(page.title)
}
```

bzip2 is decoded block by block on every thread, with or without a multistream index. gzip has no
boundaries to split on, so its decompression takes one thread and only the parsing shares out. A
truncated or corrupt dump throws `DumpFormatException` after yielding every whole page before the damage.

### Page views

```kotlin
WikiHttpClient.create().use { http ->
    val pageviews = Pageviews(http, config.userAgent)
    val january = Instant.parse("2024-01-01T00:00:00Z")
    val end = Instant.parse("2024-01-31T00:00:00Z")

    val einstein = pageviews.perArticle("en.wikipedia", "Albert Einstein", january, end)
    println(einstein.sumOf { it.views })

    val wikipedia = client.wiki(ApiEndpoint("en.wikipedia.org"))
    val volcanoes = wikipedia.lists.categoryMembers(wikipedia.ref("Category:Stratovolcanoes")).take(50).toList()
    wikipedia.pageviews(pageviews, volcanoes, january, end, PageviewGranularity.MONTHLY)
        .entries
        .sortedByDescending { (_, counts) -> counts.sumOf { it.views } }
        .take(10)
        .forEach { (page, counts) -> println("${page.title}: ${counts.sumOf { it.views }}") }

    pageviews.top("en.wikipedia", january).take(5).forEach { println("${it.rank}. ${it.title}") }
}
```

`Pageviews` reads the Wikimedia REST API's pageviews: a page's views by day or month with
`perArticle`, a whole project's by hour, day or month with `aggregate`, and a project's most read
pages of a day or a month with `top`, for people unless `agent` says otherwise. The counts start in
July 2015, `Pageviews.FIRST_DAY`, and cover Wikimedia's wikis only. A page or a period with no data
is an empty list. `wiki.pageviews` counts a wiki's own pages under the project its server names,
`en.wikipedia` for `en.wikipedia.org`, and refuses any other wiki before sending anything, since the
API would answer that it has no data. A page is one request, so ranking a category of five thousand
pages is five thousand requests: `wiki.pageviews` asks four at a time, within the client's own limit
on requests in flight, three by default, and waits out a `429` or a `5xx` as its `RetryPolicy` says,
`Retry-After` included. For many pages, a client of its own with a lower limit paces it further.

### Revision scores

```kotlin
WikiHttpClient.create().use { http ->
    val liftWing = LiftWing(http, config.userAgent)

    EventStreams(http, config.userAgent).recentChanges()
        .filter { it.matches("enwiki", setOf(0)) && it.type == "edit" && !it.isBot }
        .mapNotNull { event -> event.revisionId?.let { event.title to RevisionId(it) } }
        .collect { (title, revision) ->
            val damaging = liftWing.damaging("enwiki", revision).scoreOrNull() ?: return@collect
            if (damaging.trueProbability > 0.9) println("$title may be damaging: $revision")
        }
}
```

`LiftWing` asks Wikimedia's machine-learning service, which replaced ORES, about revisions:
`damaging` and `goodfaith` for the 33 wikis with those models, `revertRisk` for any Wikipedia,
language-agnostic unless `RevertRiskModel.MULTILINGUAL` is asked for, and `articleQuality` and
`draftQuality` where a wiki has them. `predict(model, body)` answers any other model's JSON as it is.
Every score is advisory, a classifier's guess from what editors did before, so a bot that acts on one
should use a cautious threshold and leave the last word to a person. A revision LiftWing cannot score,
deleted, hidden, missing, or for revert risk the first of its page, is a `LiftWingResult.Unscorable`
saying why, and a model or wiki LiftWing does not have throws `WikiError.Api` with the code
`nosuchmodel`. A wiki's own revisions are scored a few at a time, under the prefix and language its
site information gives, and any wiki that is not Wikimedia's is refused before anything is sent:

```kotlin
val wikipedia = client.wiki(ApiEndpoint("en.wikipedia.org"))
wikipedia.revertRisk(liftWing, listOf(RevisionId(1383620073))).forEach { (revision, result) ->
    when (result) {
        is LiftWingResult.Scored -> println("$revision: ${result.score.probability}")
        is LiftWingResult.Unscorable -> println("$revision: ${result.reason}")
    }
}
```

Without a token, LiftWing allows 50,000 requests an hour and 15 a second, counted by address or user
agent. An OAuth 2.0 access token doubles the hourly limit and raises the other to 100 a second: pass it
as `LiftWing(http, userAgent, authorization = { token })`, on a client of its own. A `429` or a `5xx` is
waited out as the `RetryPolicy` says, `Retry-After` included.

## Testing a bot

```kotlin
class VolcanoBotTest {
    @Test
    fun savesTheNewText() = runTest {
        val pages = FakePageService("volcano" to "old")
        val wiki = FakeWiki(pages)

        val report = wiki.botRun(StopPolicy.NONE) {
            source(flowOf(wiki.ref("volcano")))
            transform { page -> Edit(page.text + " more", "adding") }
            dryRun = false
        }

        assertEquals(1, report.saved)
        assertEquals("old more", pages.text("volcano"))
    }
}
```

`FakeWiki` is a `Wiki` over pages held in memory, so a bot's own tests run in milliseconds and
need no network. Only the pages are faked: any other service throws unless the test passes one in,
so a test gives the run a fixed source, as above, or a `lists` of its own. That is deliberate: a
fake that answered every listing with nothing would let a bot that does nothing pass.
`FakePageService` records every edit and can be told to refuse some. `MockTransport` answers raw
API requests from JSON, for testing at the level of the protocol, and `FailOnDeprecation` turns any
deprecation warning a wiki sends into a test failure.

A test can also run against a real wiki once and offline after that. A `Cassette` is an HTTP engine
that records what the client sends and what comes back, logging in and uploads included, then
answers the same requests from its file:

```kotlin
@Test
fun savesOnTheTestWiki() = runTest {
    val cassette = Cassette.auto(Path("src/jvmTest/resources/cassettes/save.json"))
    WikiClient(config, credentials, engine = cassette.engine()).use { client ->
        val wiki = client.wiki(ApiEndpoint("test.wikipedia.org"))
        val saved = wiki.pages.edit(wiki.ref("Sandbox")) { text = "Hello."; summary = "test" }
        assertIs<EditOutcome.Saved>(saved)
    }
    cassette.save()
    cassette.close()
}
```

`Cassette.auto` records when the file does not exist and replays when it does; `record` and `replay`
choose one. A request is matched on its method, URL and parameters, in any order, leaving out the
ones that change from run to run: `maxlag`, `origin`, `curtimestamp`, passwords and every `*token`.
The same request asked twice gets its recorded answers in turn, and one with no answer fails with an
`AssertionError` naming the recorded request nearest to it. The file is JSON that diffs well and holds
no secret: no passwords, no request headers, so no `Authorization` or cookies, no `Set-Cookie`, a token
in an answer written as `[redacted]+\`, and an uploaded file kept as its size and SHA-256. A cassette
closed without `save` writes nothing, so a failed recording leaves no file behind. Event streams
cannot be recorded.

## Configuration and logging

### kwikibot.toml

`kwikibot init-config` writes a commented starter file. kwikibot looks for one at
`$KWIKIBOT_CONFIG`, then in the working directory, then the home directory, then in
`$XDG_CONFIG_HOME/kwikibot` (or `~/.config/kwikibot`), then in `%APPDATA%\kwikibot`.

A file found in the working directory was not chosen by name, and anyone who can write to that
directory could have put it there. So kwikibot refuses to log in to a `server` such a file names:
name the file with `--config`, or set `$KWIKIBOT_CONFIG` to its absolute path, to use it with a
login. A file that names a Wikimedia wiki with `lang` and `family` needs neither.

| Section | Keys |
|---|---|
| `[bot]` | `name`, `version`, `contact`: the user agent |
| `[wiki]` | `lang` and `family`, or `server` and `scriptPath` |
| `[throttle]` | `read`, `write` |
| `[login]` | `account`, `botName`, `passwordEnv`, `optional` |
| `[oauth]` | `tokenEnv`, `username`, `optional`; used in place of `[login]` when its token is set |
| `[oauth1]` | `consumerKeyEnv`, `consumerSecretEnv`, `accessTokenEnv`, `accessSecretEnv`, `username`, `optional`; used in place of `[login]` when its variables are set, and refused beside an `[oauth]` whose token is set |
| `[run]` | `readConcurrency`, `writeConcurrency`, `readBatch` |
| `[http]` | `maxConcurrentRequests`, `maxIdleConnections`, `timeout` |
| `[retry]` | `maxRetries`, `initialDelay`, `maxDelay`, `relogins` |
| `[cache]` | `path`, `ttl` |
| top level | `maxlag` |

Durations are written `"100ms"` or `"10s"`. An unknown key is a warning, not an error. Without a
`[wiki]` section the wiki is en.wiktionary, and `[oauth]` is used in place of `[login]` only when
its token is set. The file holds no secrets: `passwordEnv` and `tokenEnv` name the environment
variables to read them from, `KWIKIBOT_PASSWORD` and `KWIKIBOT_OAUTH_TOKEN` unless they say
otherwise, and `[oauth1]` names four, `KWIKIBOT_OAUTH_CONSUMER_KEY`, `KWIKIBOT_OAUTH_CONSUMER_SECRET`,
`KWIKIBOT_OAUTH_ACCESS_TOKEN` and `KWIKIBOT_OAUTH_ACCESS_SECRET` unless it says otherwise. Since `$KWIKIBOT_CONFIG` is searched first, it overrides a file in the working or home
directory.

### Logging

The library logs through [kotlin-logging](https://github.com/oshai/kotlin-logging), each line under
the name of the class that logs it, such as `com.fenakhay.kwikibot.net.auth.LoginManager`. The
names are the same on every platform. Where the lines go is not:

- On the JVM, to SLF4J. Pick a binding, such as `org.slf4j:slf4j-simple:2.0.20`.
- On macOS, to the unified log; on Linux and Windows, to standard output, errors to standard error.
  Both from `INFO` up.
- On JavaScript, to the console from `INFO` up.

A command-line bot on macOS, Linux or Windows usually wants its log on standard error, out of the
way of what it prints. In `nativeMain`, with `io.github.oshai:kotlin-logging:8.0.4` as a
dependency of your own:

```kotlin
@OptIn(ExperimentalForeignApi::class)
object StandardError : Appender {
    override fun log(loggingEvent: KLoggingEvent) {
        fputs(KotlinLoggingConfiguration.direct.formatter.formatMessage(loggingEvent) + "\n", stderr)
    }
}

fun quietLogging() {
    KotlinLoggingConfiguration.loggerFactory = DirectLoggerFactory
    KotlinLoggingConfiguration.direct.logLevel = Level.WARN
    KotlinLoggingConfiguration.direct.appender = StandardError
}
```

`DirectLoggerFactory` is already the default on Linux and Windows; macOS needs it set.
kotlin-logging also prints a line of its own when it starts. `logStartupMessage = false` turns it
off, as does `KOTLIN_LOGGING_STARTUP_MESSAGE=false` in the environment.

## Running on Wikimedia wikis

A bot on a Wikimedia wiki runs under [the bot policy](https://meta.wikimedia.org/wiki/Bot_policy)
of that wiki, and under Wikimedia's
[User-Agent policy](https://foundation.wikimedia.org/wiki/Policy:Wikimedia_Foundation_User-Agent_Policy),
[API etiquette](https://www.mediawiki.org/wiki/API:Etiquette) and
[rate limits](https://www.mediawiki.org/wiki/Wikimedia_APIs/Rate_limits). Before saving anything:

1. **Give the bot its own account**, and ask the wiki's community for approval as its policy says.
   Most allow a limited trial before approval.
2. **Run it dry first**, and read the diffs it would make. A trial comes before the bot flag, and
   `botMain` refuses `--save` for an account outside the bot group unless `--trial` says this is
   one: `--save --trial --limit 20`. A trial needs `--limit`, which counts pages taken from the
   source, not edits, so `--limit 20` works through twenty pages however many it changes.
3. **Ask for the bot flag** once approved. Flagged bots are exempt from Wikimedia's API rate
   limits, and their edits stay out of most people's recent changes. `kwikibot whoami` prints
   `bot: true` once the flag is there.
4. **Give people a way to stop it**: a stop page that says `false` until someone changes it, and an
   operator who answers on the bot's talk page.

What kwikibot does without being asked, and where to change it:

| | Default | Setting |
|---|---|---|
| User agent | Required, with a contact | `WikiConfig.userAgent` |
| `maxlag` | 5 seconds | `WikiConfig.maxlag` |
| Pacing | At least 100 ms between reads and 10 s between writes | `WikiConfig.throttle` |
| Retries | 5, waiting 1, 2, 4, 8 and 16 s, or as long as `Retry-After` asks | `WikiConfig.retry` |
| Session loss | Logs back in, up to 3 times in ten minutes | `WikiConfig.relogins` |
| Saving | A dry run | `dryRun`, `--save` |
| Requests in flight | 3 at a time, to every wiki of a client together | `HttpSettings.maxConcurrentRequests`, `--http-connections` |
| Concurrency of a run | 4 pages read and 1 written at a time | `readConcurrency`, `writeConcurrency` |
| `{{nobots}}` | Not checked | `exclusionPolicy` |
| Stop page | None | `stopPolicy`, `--stop-page` |
| Edit conflicts | Read again and transformed again, up to 2 times | `conflictRetries` |

Wikimedia asks for no more than three requests at a time, and a client sends no more than that
however many pages a run works on: a request with no room waits for one in flight to be answered.
Raise `maxConcurrentRequests` only for a wiki whose operators allow more. Wikimedia also holds an
account without a bot flag to a number of requests a minute that the default read pacing can exceed.
A request over the limit is answered `429`, and kwikibot waits as long as the answer asks. Every
wiki opened on one `WikiClient` shares one throttle, so a pause Wikidata asks for holds back
Wiktionary too.

## Deploying to Toolforge

[Toolforge](https://wikitech.wikimedia.org/wiki/Portal:Toolforge) runs a bot's jar on its `jdk21`
image, which runs the Java 21 the library is built for, and `kwikibot toolforge init` writes the
[`jobs.yaml`](https://wikitech.wikimedia.org/wiki/Help:Toolforge/Running_jobs#Loading_jobs_from_a_YAML_file)
that runs it.

First build one jar holding the bot and everything it needs, with a task like this in the bot's
`build.gradle.kts`, and `./gradlew fatJar`:

```kotlin
tasks.register<Jar>("fatJar") {
    archiveClassifier.set("all")
    manifest { attributes("Main-Class" to "com.example.MyBotKt") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}
```

Then write the job, beside the bot's `kwikibot.toml`:

```
$ kwikibot toolforge init --name oldtonew --jar mybot-all.jar --schedule @daily --state state \
    --mem 1Gi --java-option -XX:MaxRAMPercentage=75 --args --save --args transcludes:Template:old
wrote jobs.yaml
Create the envvars the credentials are read from; each command asks for its value:
  toolforge envvars create KWIKIBOT_PASSWORD
Then load the job from the tool's home directory:
  toolforge jobs load jobs.yaml
$ cat jobs.yaml
- name: "oldtonew"
  command: "java '-XX:MaxRAMPercentage=75' -jar mybot-all.jar --state state --resume --save transcludes:Template:old"
  image: "jdk21"
  schedule: "@daily"
  mem: "1Gi"
```

Copy the jar, `kwikibot.toml` and `jobs.yaml` to the tool's home directory, `become` the tool on
`login.toolforge.org`, and run the lines it printed. A job starts in the tool's home directory, so
the bot finds its `kwikibot.toml` there and `--jar` is a path relative to it.

- `--schedule` takes five cron fields or `@hourly`, `@daily`, `@weekly`, `@monthly` or `@yearly`,
  which Toolforge runs at a time of its choosing within the period. `--continuous` runs the bot all
  the time and starts it again whenever it stops. With neither, the job runs once, when it is loaded.
- `--state DIR` adds `--state DIR --resume`, so a restarted job or the next scheduled run carries on
  where the last one stopped. `--args` are the bot's own arguments, after these; repeat it for each.
- `--mem` and `--cpu` take Kubernetes quantities such as `1Gi` and `0.5`; Toolforge gives 512Mi and
  0.1 without them. The JVM takes a quarter of the memory limit for its heap unless
  `--java-option -XX:MaxRAMPercentage=75` says otherwise. `--emails` is `none`, `all`, `onfinish`
  or `onfailure`.
- The envvar lines name each variable the bot's `kwikibot.toml` reads a secret from, from
  `--config` or the search path, and never a value: `toolforge envvars create` asks for it, which
  keeps it out of shell history. The command warns when there is no `kwikibot.toml`, or its
  `[bot] contact` is empty or still the one `init-config` writes.
- Toolforge runs the command through `/bin/sh`. Every word that needs it is in single quotes, a
  single quote in it written `'\''`, so nothing in the jar path or the arguments is expanded:
  `$TOOL_DATA_DIR` stays as written. Every string in the YAML is double-quoted with its escapes, so
  `@daily`, `0.10` or `yes` reads back as the string it is.
- It writes one job, to a file of its own, refuses to overwrite one without `--force`, and never adds
  to an existing `jobs.yaml`. `--output` names another file, and jobs from several files can be
  pasted into one list.

## From JavaScript and TypeScript

```bash
npm install kwikibot
```

The package is CommonJS with TypeScript definitions, and needs Node 26 or newer. Its everyday names,
such as `connect`, `BotPassword` and `parse`, come from `"kwikibot"`, and the rest from the area they
belong to, such as `kwikibot/wikitext` or `kwikibot/fleet`:

```js
import { connect } from "kwikibot";

const contact = "https://en.wiktionary.org/wiki/User:MyBot";
const wiki = await connect("en.wiktionary.org", contact);

const page = await wiki.page("volcano");
for (const template of page.wikitext().templates("col")) {
  console.log(template.parameters.map((p) => p.value));
}

let seen = 0;
for await (const title of wiki.categoryMembers("English lemmas")) {
  console.log(title);
  if (++seen === 10) break;
}

wiki.close();
```

`page` resolves to `null` for a page that does not exist. Listings are async iterables that fetch
as the loop asks, so `break` ends the paging. A bot run takes a transform that returns the page's
new text, or `null` to leave the page alone, and may return a promise of either:

```js
import { BotPassword, connect, parse } from "kwikibot";

const login = new BotPassword("MyBot", "task", process.env.MYBOT_PASSWORD);
const bot = await connect("en.wikipedia.org", contact, login);

const report = await bot.run(
  ["Mount Etna", "Mount Vesuvius"],
  "adding [[Category:Volcanoes]]",
  (text) => {
    const code = parse(text);
    if (code.categories().includes("Volcanoes")) return null;
    return code.addCategory("Volcanoes").toString();
  },
  false,
  (change) => console.log(change.diff),
);
console.log(`${report.pending} pages would change`);
bot.close();
```

The run above only computes its edits; `true` as the fourth argument saves them. A page the wiki
refuses is a problem in the report. A transform that throws, or returns anything but text or
`null`, stops the run, and its promise rejects with that error.

A run from JavaScript takes an array of titles; to run over a listing, collect it first with
`Array.fromAsync`. It has no stop page and does not check `{{nobots}}`, so a transform that should
respect it returns `null` when `code.templates("nobots").length` is not zero. Pacing is fixed at
100 ms between reads and 10 s between saves.

`connect` takes the wiki's host name, and a fourth argument for a `scriptPath` other than `/w`;
`detect(url, contact)` finds both from any page URL. Requests go out as
`kwikibot/<version>` with your contact; the bot's own name cannot be set.

The package covers the parser (`parse`), titles and signature times, reading and editing pages,
category members, search, transclusions and history, Wikibase entities, SPARQL (`sparql`) and bot
runs. Revision ids are numbers and lists are arrays. Everything else in the library is for Kotlin.
It runs in browsers too, through a bundler, where logging in works only from a page on the wiki's
own site (see [Platforms](#platforms)). It logs to the console from `INFO` up, the login included,
and the level cannot be set from JavaScript. The package is built from the
[kwikibot-js](kwikibot-js) directory.

## The kwikibot tool

`kwikibot` answers the first question of any misbehaving bot: is it me or the wiki? It is a
Kotlin/Native binary, so it needs no JDK and starts in milliseconds.

```bash
brew install fenakhay/tap/kwikibot
```

```bash
scoop bucket add kwikibot https://github.com/fenakhay/kwikibot
scoop install kwikibot
```

Debian, RPM and Arch Linux packages for x64 Linux are attached to each
[release](https://github.com/fenakhay/kwikibot/releases), as are plain archives for macOS on Apple
Silicon, Linux and Windows. `SHA256SUMS` covers every file. Each package names what the binary needs,
so `apt install ./kwikibot_*.deb`, `dnf install ./kwikibot-*.rpm` or `pacman -U kwikibot-*.pkg.tar.zst`
brings it in: glibc 2.17 or later, zlib, `libcrypt.so.1` and the system's trusted certificates. The
binary is built against glibc, so Alpine and other musl systems cannot run it. It finds the certificate
bundle where Debian, Fedora, openSUSE and Arch keep it, and `SSL_CERT_FILE` names another.

Each release also carries `kwikibot-<version>.spdx.json`, the SPDX bill of materials of the
repository's dependencies, and GitHub attests where every file was built and which SBOM goes with it.
`gh attestation verify kwikibot_1.5.0_amd64.deb --repo fenakhay/kwikibot` checks a download.

```
$ kwikibot --help
Usage: kwikibot [<options>] <command> [<args>]...

  Talk to a MediaWiki wiki.

Commands:
  whoami          Show the account the wiki sees.
  get             Print the wikitext of a page.
  login           Log in and report the result.
  init-config     Write a starter kwikibot.toml.
  config          Show the configuration in effect.
  detect          Find the api.php of the wiki at a URL.
  version         Show the library and runtime versions.
  toolforge       Run a bot on Wikimedia Toolforge.
  run             Run a bot script, a .bot.kts file.
  shell           Run Kotlin a line at a time against the wiki.
  undo-run        Undo the edits a run saved, from its --state directory.
  compare-render  Show how pages render with changed templates and modules.
  init-script     Write a starter bot script to run with kwikibot run.
  scripts         List the bot scripts kwikibot run knows by name.
  completion      Print the tab-completion script for bash, zsh or fish.

$ kwikibot detect https://en.wiktionary.org
api:        https://en.wiktionary.org/w/api.php
server:     en.wiktionary.org
scriptPath: /w
```

`whoami` and `login` say what the wiki makes of your credentials, `config` shows the configuration
actually in effect, and `version` gives you the line to paste into a bug report. The commands that
talk to a wiki take `--lang`, `--family`, `--contact`, `--config`, `--account` and `--bot-name`.
With the last two the password is read from `KWIKIBOT_PASSWORD`, and without them the login comes
from `kwikibot.toml`. Without a `kwikibot.toml`, `--contact` is required. It logs to standard
error. `toolforge init` writes the job that runs a bot on Toolforge, as
[Deploying to Toolforge](#deploying-to-toolforge) shows.

The Linux packages install the bash and fish completions and a manual page, `man kwikibot`, and
Homebrew installs the completions. `kwikibot completion bash`, `zsh` or `fish` prints the script for
any other install; for zsh, add `source <(kwikibot completion zsh)` to `~/.zshrc`, since the script
sets up completion itself and is not one to put on `fpath`.

## Compatibility

| MediaWiki | |
|---|---|
| Wikimedia production, the weekly `-wmf` builds | Supported. The live tests read from it, and the record of its API is checked weekly. |
| The current LTS and the latest release, 1.43 and 1.46 today | Supported. CI starts each in Docker and runs `LocalWikiTest` against it, failing on any warning the wiki gives. |
| 1.39 to 1.42 | Supported, not tested in CI. A value MediaWiki has since renamed is sent the way the wiki takes it. Before 1.41, opening a wiki draws one harmless warning, for a site property the release does not have. |
| Older than 1.39 | Not supported. Opening one logs a warning instead of refusing. |

The library checks a version number only where it cannot ask the wiki. A renamed value is chosen
from the wiki's `paraminfo` instead, so a third-party wiki on an old release is handled the same
way as Wikimedia's weekly builds.

### MediaWiki's deprecations

kwikibot looks for them in three places:

- Before sending a value MediaWiki has renamed, kwikibot asks the wiki which spellings it accepts
  and sends the first one it has not deprecated.
- A response that uses something deprecated carries a warning with the code `deprecation`.
  `WikiConfig.onWarning` hears every warning and by default logs each one once, deprecations at
  `WARN`. kwikibot avoids deprecated values, so a deprecation warning means something needs fixing.
- `api-surface.tsv` records the API of five Wikimedia wikis, and the build checks every value
  kwikibot sends against it. A weekly job compares the file with the wikis and reports what
  changed, marking anything kwikibot uses.

When MediaWiki deprecates the value behind one of kwikibot's enum entries, the entry is marked
`@Deprecated` with its replacement, and keeps working because it is sent as the replacement. When
the value is gone from every reference wiki, the deprecation becomes an error, and the entry is
removed at the next major release. Every message has the same form:

```
MediaWiki 1.46 (T319141) deprecated parse prop=sections; use TOC_DATA. Deprecated since kwikibot 1.2.0.
```

### kwikibot's own API

Kotlin's [ABI validation](https://kotlinlang.org/docs/gradle-binary-compatibility-validation.html)
records the public API of every published module, in `*/api/*.api` for the JVM and
`*/api/*.klib.api` for the other platforms, and the build fails on any change it does not expect.
[CHANGELOG.md](CHANGELOG.md) lists every release's changes, its deprecations and what is pending
removal. 1.4.0, the release that made kwikibot multiplatform, breaks compatibility with 1.3 despite
its number; the changelog says how.

## Building

The build runs on JDK 25, which has to be installed; the published JVM jars target Java 21. Gradle
downloads the rest on the first build: the Kotlin/Native toolchain into `~/.konan`, and Node.js 26
and Yarn for the JavaScript tests.

```bash
./gradlew check
```

That runs every module's tests on the JVM, on Node and as a native binary for the machine it runs
on, and the npm package's in headless Chrome as well, which has to be installed. It also runs
detekt, Spotless, the ABI check and the coverage gates. Coverage is measured on the JVM, which runs
every common test. The macOS targets build only on a Mac. A Mac compiles and links the Linux and
Windows tests without running them; CI runs them on Linux and Windows.

Tests never touch the network: they replay recorded API responses. The live tests run on the JVM,
read from production wikis and write **only** to `test.wikipedia.org` sandbox pages:

```bash
./gradlew liveTest
```

The same tests can run against a throwaway MediaWiki in Docker, where they may write anywhere. Any
tag of the official image works, such as `lts`, `latest` or `1.39`, and a port can follow it, 8080
by default. `start.sh` installs the wiki on SQLite with an account, `Admin`, that the tests log in to
through a bot password, and enables AbuseFilter where the release bundles it. Every password in it is
test data for a container that is thrown away. `createBotPassword.php` refuses a bot password shorter
than 32 characters; `KWIKI_MEDIAWIKI_BOT_PASSWORD` replaces the default one, which `LocalWikiTest`
also defaults to:

```bash
bash .github/mediawiki/start.sh lts
KWIKI_MEDIAWIKI=http://localhost:8080 ./gradlew :kwikibot-client:liveTest --tests '*LocalWikiTest'
docker rm -f kwikibot-mediawiki
```

`start.sh` also lets the wiki upload from URLs on `localhost`, the container itself, and gives a sysop
the `upload_by_url` right, so `LocalWikiTest` has the wiki fetch a file it serves.

`LocalOAuth1Test` logs in to that wiki with OAuth 1.0a, edits and uploads, and checks that a wrong secret
is refused. The image does not bundle the OAuth extension, so `oauth.sh` clones the branch matching the
release into the container, installs it and prints an owner-only consumer for `Admin` as variables:

```bash
bash .github/mediawiki/start.sh lts
eval "$(bash .github/mediawiki/oauth.sh 8080)"
KWIKI_MEDIAWIKI=http://localhost:8080 ./gradlew :kwikibot-client:liveTest --tests '*LocalOAuth1Test'
docker rm -f kwikibot-mediawiki
```

The parser has [benchmarks](kwikibot-benchmarks/README.md) on the JVM and as a native macOS binary,
over the same 230 real pages the round-trip test replays, with a committed baseline:

```bash
./gradlew :kwikibot-benchmarks:compareToBaseline
```

That fails if anything got slower by more than its error bars. The committed baseline comes from
one machine, so run `recordBaseline` on yours before comparing. Memory is measured separately, with
`measureAllocations` for the bytes allocated per character parsed and `runRetention` for how much
of a finished run is still held, since a benchmark that runs faster can still be the one that will
not fit.

## License

MPL-2.0. See [LICENSE](LICENSE).
