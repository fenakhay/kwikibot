# Installing

kwikibot comes three ways: the Kotlin library on Maven Central, the same library compiled to
JavaScript as the npm package `kwikibot`, and the `kwikibot` command-line tool.

## Adding the library

=== "Kotlin"

    ```kotlin
    kotlin {
        sourceSets {
            commonMain.dependencies {
                implementation("com.fenakhay.kwikibot:kwikibot:1.6.0")
            }
            commonTest.dependencies {
                implementation("com.fenakhay.kwikibot:kwikibot-testkit:1.6.0")
            }
        }
    }
    ```

=== "TypeScript"

    ```bash
    npm install kwikibot
    ```

In Kotlin, Gradle picks the build for each platform from one set of coordinates, so a
multiplatform project depends on kwikibot once, in `commonMain`. `kwikibot-testkit` holds the fake
wiki and the recorded sessions for tests; see [Testing a bot](../guides/testing.md).

The npm package is CommonJS with TypeScript definitions, and needs Node 22.3 or newer. Up to 1.4.0
it was called `@fenakhay/kwikibot`: to move, run `npm uninstall @fenakhay/kwikibot`, then
`npm install kwikibot`, and import from `"kwikibot"`. The test kit is part of the package, so there
is nothing else to install for tests.

To check the setup, print the library's version:

=== "Kotlin"

    ```kotlin
    import com.fenakhay.kwikibot.net.Kwikibot

    fun main() {
        println(Kwikibot.version)
    }
    ```

=== "TypeScript"

    ```typescript
    import { libraryVersion } from "kwikibot/client";

    console.log(libraryVersion());
    ```

The everyday names come from the package itself, as `import { connect, parse } from "kwikibot"`, and the rest
from the area they belong to, as `libraryVersion` from `"kwikibot/client"` here:

| Import from | What it holds |
|---|---|
| `kwikibot` | `connect`, `connectWith`, `connectFamily`, `detect`, `Wiki`, `Page`, `Revision`, `User`, `EditResult`, the logins, `parse`, `Wikitext`, `Template`, `parseTitle`, `Title`, `PageSource`, `PageEdit`, `skipPage`, `botMain`, `BotStart` and `describeError` |
| `kwikibot/client` | The wiki's services, connection options, site information and the library's version |
| `kwikibot/errors` | `describeError`, `ErrorInfo` and `ThrownValue` |
| `kwikibot/wikitext` | The parser, nodes, tables, text scopes, fixes, cosmetic changes and diffs |
| `kwikibot/titles` | Titles, namespaces, families, endpoints, timestamps, signatures and day titles |
| `kwikibot/bot` | Bot runs, page sources, options, stop policies, run state, reports, progress and `botMain` |
| `kwikibot/dumps` | XML dumps, in Node and in browsers |
| `kwikibot/wikibase` | Entities, claims, snaks, data values, lexemes and constraints |
| `kwikibot/sparql` | SPARQL, PetScan and PagePile |
| `kwikibot/events` | EventStreams |
| `kwikibot/services` | Page views and Lift Wing |
| `kwikibot/fleet` | Fleets, schedules, accounts and metrics |
| `kwikibot/proofread` | ProofreadPage |
| `kwikibot/testing` | Fake wikis, the mock transport and cassettes |

CommonJS code uses `require("kwikibot/wikitext")` and so on. In the package, revision ids are numbers, lists are
arrays and times are `Date`s.

The package covers the parser, titles and signature times, reading and editing pages, files, listings,
history, Wikibase entities, SPARQL, event streams, page views, revision scores, XML dumps, bot runs and
fleets, and the fakes and cassettes for testing: every guide shows its examples in TypeScript beside the
Kotlin. The [Wiktionary](../guides/wiktionary.md) module, bot scripts and the
[command-line tool](../guides/cli.md) are for Kotlin and the shell only.

### A JVM-only project

A Kotlin/JVM project uses the same coordinates:

```kotlin
dependencies {
    implementation("com.fenakhay.kwikibot:kwikibot:1.6.0")
    testImplementation("com.fenakhay.kwikibot:kwikibot-testkit:1.6.0")
}
```

On the JVM, add an SLF4J binding as well (see [Requirements](#requirements)).

### A version catalog

```toml
[versions]
kwikibot = "1.6.0"

[libraries]
kwikibot = { module = "com.fenakhay.kwikibot:kwikibot", version.ref = "kwikibot" }
kwikibot-testkit = { module = "com.fenakhay.kwikibot:kwikibot-testkit", version.ref = "kwikibot" }
```

```kotlin
implementation(libs.kwikibot)
```

### Maven

Maven does not read Gradle's metadata, so a Maven project names the JVM artifact, which ends in
`-jvm`:

```xml
<dependency>
  <groupId>com.fenakhay.kwikibot</groupId>
  <artifactId>kwikibot-jvm</artifactId>
  <version>1.6.0</version>
</dependency>
```

On Maven, `kwikibot-js` is the umbrella's Kotlin/JS artifact, for Kotlin projects. The npm package
is a separate thing, built for JavaScript and TypeScript programs.

## Requirements

| | Needs |
|---|---|
| Kotlin/JVM project | Kotlin 2.4 or newer, and JDK 21 or newer to run. Gradle resolves `kotlin-stdlib` to 2.5.0, the version kwikibot is built with |
| Kotlin/Native or Kotlin/JS project | Kotlin 2.5.0 or newer: Kotlin 2.4 cannot read klibs built by 2.5 |
| npm package | Node 22.3 or newer |
| A wiki | MediaWiki 1.39 or newer, see [Compatibility](../reference/compatibility.md) |

!!! warning "On the JVM, add an SLF4J binding"
    The library logs through SLF4J and ships no binding. Without one, SLF4J prints a warning and
    drops every line, retries and logins included. A command-line bot adds:

    ```kotlin
    dependencies {
        runtimeOnly("org.slf4j:slf4j-simple:2.0.20")
    }
    ```

    See [Logging](../guides/configuration.md#logging).

On JavaScript, `wiki.signatures()` reads a wiki's time zone, such as `Europe/Paris`, through the
runtime's `Intl`, which Node and browsers ship, so nothing loads a time zone database.
kotlinx-datetime's own `TimeZoneContext.System.get` knows no named zone there until `@js-joda/timezone` is
loaded, which matters only to code that calls it.

## Modules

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
the IDE has documentation to show and a debugger has code to step into.

!!! note "Kotlin only"
    The modules are a choice for Kotlin projects. The npm package is one package, with its own API
    over the parser, the client, Wikibase, bot runs, fleets and the test kit; it does not include
    `kwikibot-wiktionary` or `kwikibot-scripting`.

## The command-line tool

`kwikibot` is a Kotlin/Native binary, so it needs no JDK. With Homebrew:

```bash
brew install fenakhay/tap/kwikibot
```

On Windows, with Scoop:

```bash
scoop bucket add kwikibot https://github.com/fenakhay/kwikibot
scoop install kwikibot
```

For x64 Linux, Debian, RPM and Arch Linux packages are attached to each
[release](https://github.com/fenakhay/kwikibot/releases), as are plain archives for macOS on Apple
Silicon, Linux and Windows. `SHA256SUMS` covers every file. Each package names what the binary
needs, so the package manager brings it in:

```bash
apt install ./kwikibot_*.deb
dnf install ./kwikibot-*.rpm
pacman -U kwikibot-*.pkg.tar.zst
```

The binary needs glibc 2.17 or later, zlib, `libcrypt.so.1` and the system's trusted certificates.
It is built against glibc, so Alpine and other musl systems cannot run it.
[The kwikibot tool](../guides/cli.md) lists its commands and explains how to verify a download.
