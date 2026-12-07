# Building

kwikibot builds with Gradle. To build it and run every check CI runs on your machine:

```bash
./gradlew check
```

The build runs on JDK 25, which has to be installed; the published JVM jars target Java 21. Gradle
downloads the rest on the first build: the Kotlin/Native toolchain into `~/.konan`, and Node.js 26
and Yarn for the JavaScript tests. The npm package's tests also run in headless Chrome, which has to
be installed.

## What `check` runs

`check` runs every module's tests on the JVM, on Node and as a native binary for the machine it runs
on, and the npm package's in headless Chrome as well. It also runs detekt, Spotless, the ABI check
and the coverage gates. Coverage is measured on the JVM, which runs every common test.

The macOS targets build only on a Mac. Each machine compiles, links and runs the native tests of its
own platform only; CI runs the Linux and Windows ones on Linux and Windows.

Tests never touch the network: they replay recorded API responses.

## Live tests

The live tests run on the JVM, read from production wikis and write only to `test.wikipedia.org`
sandbox pages:

```bash
./gradlew liveTest
```

### Against a local MediaWiki

The same tests can run against a throwaway MediaWiki in Docker, where they may write anywhere. Any
tag of the official image works, such as `lts`, `latest` or `1.39`, and a port can follow it, 8080
by default:

```bash
bash .github/mediawiki/start.sh lts
KWIKI_MEDIAWIKI=http://localhost:8080 ./gradlew :kwikibot-client:liveTest --tests '*LocalWikiTest'
docker rm -f kwikibot-mediawiki
```

`start.sh` installs the wiki on SQLite with an account, `Admin`, that the tests log in to through a
bot password, and enables AbuseFilter where the release bundles it. Every password in it is test
data for a container that is thrown away. `createBotPassword.php` refuses a bot password shorter
than 32 characters; `KWIKI_MEDIAWIKI_BOT_PASSWORD` replaces the default one, which `LocalWikiTest`
also defaults to.

`start.sh` also lets the wiki upload from URLs on `localhost`, the container itself, and gives a
sysop the `upload_by_url` right, so `LocalWikiTest` has the wiki fetch a file it serves.

### OAuth 1.0a

`LocalOAuth1Test` logs in to that wiki with OAuth 1.0a, edits and uploads, and checks that a wrong
secret is refused. The image does not bundle the OAuth extension, so `oauth.sh` clones the branch
matching the release into the container, installs it and prints an owner-only consumer for `Admin`
as variables:

```bash
bash .github/mediawiki/start.sh lts
eval "$(bash .github/mediawiki/oauth.sh 8080)"
KWIKI_MEDIAWIKI=http://localhost:8080 ./gradlew :kwikibot-client:liveTest --tests '*LocalOAuth1Test'
docker rm -f kwikibot-mediawiki
```

## The npm package

The npm package is built into `kwikibot-js/build/dist/js/productionLibrary`, the directory the
release publishes from. `npm pack` turns it into the tarball you would install:

```bash
./gradlew :kwikibot-js:jsNodeProductionLibraryDistribution
npm pack ./kwikibot-js/build/dist/js/productionLibrary
```

CI installs that tarball in `kwikibot-js/smoke` and runs the programs there, among them the
TypeScript ones under `typed/`, which `tsc` type-checks against the package's definitions.
`check_ts_coverage.py` fails when an export of the package has no use in those programs, and
`check_ts_unions.py` when a union of string literals in the definitions misses a value or has one
too many.

## A change to the public API

The public API of every published module is recorded, the Kotlin one in `*/api/*.api` and
`*/api/*.klib.api`, and the npm package's TypeScript definitions in `kwikibot-js/api/npm/`, one file for
the package's own names and one for each of its areas. `check` fails when the API differs from the record.
After a change you meant, record it again and commit the diff with the change:

```bash
./gradlew updateKotlinAbi
./gradlew :kwikibot-js:updateJsApi
```

A new npm export also needs a line in `kwikibot-js/api/areas.tsv`, which names the area it is imported
from, such as `wikitext` for `kwikibot/wikitext`, or `root,client` for one of the everyday names that the
package itself exports too. The build fails on an export without a line, and on a line for something the
package no longer exports.

## Code for more than one language

The npm package's wrappers in `kwikibot-js` only convert between JavaScript and Kotlin types. What a
wrapper would otherwise decide itself, such as an option's default, the order a bot run's settings are
applied in, or the name an error kind or an edit refusal goes by, lives in `kwikibot-bindings`, one package
for each of the npm package's areas, so that a wrapper for another language reuses it rather than copying
it. The module is not published: the npm package bundles it.

[Compatibility](../reference/compatibility.md#kwikibots-own-api) says how a change to the API is
released.

## Benchmarks

The parser has [benchmarks](https://github.com/fenakhay/kwikibot/blob/main/kwikibot-benchmarks/README.md)
on the JVM and as a native macOS binary, over the same 230 real pages the round-trip test replays,
with a committed baseline:

```bash
./gradlew :kwikibot-benchmarks:compareToBaseline
```

That fails if anything got slower by more than its error bars. The committed baseline comes from
one machine, so run `recordBaseline` on yours before comparing:

```bash
./gradlew :kwikibot-benchmarks:recordBaseline
./gradlew :kwikibot-benchmarks:compareToBaseline
```

Memory is measured separately, with `measureAllocations` for the bytes allocated per character
parsed and `runRetention` for how much of a finished run is still held, since a benchmark that runs
faster can still be the one that will not fit.

## Documentation

This site is built with [Zensical](https://zensical.org) from `docs/` and `zensical.toml`, and the
API reference with Dokka. To preview the guides as you write them:

```bash
pip install -r .github/docs-requirements.txt
mkdir -p docs/brand && cp brand/*.svg docs/brand/
zensical serve
```

`docs/brand/` and `site/` are build output and ignored by git. The whole site, as the Docs workflow
publishes it, comes from one script: the guides and the API reference of `main` under `out/dev/`, and
of the latest release at the root.

```bash
.github/scripts/build_docs.sh out
```
