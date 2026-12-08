# Platforms

kwikibot runs on the JVM, macOS on Apple Silicon, Linux (x64), Windows (x64) and JavaScript, in
Node and in browsers. Every module builds for every one of them from the same `commonMain` code,
with one API, so code written against that API in `commonMain` compiles for all of them. The npm
package is the JavaScript build, with an API of its own for JavaScript and TypeScript.

Where the platforms differ, it is in what each one offers: an HTTP stack, files, threads and a
terminal.

## What differs

| | JVM | macOS, Linux, Windows | Node | Browser |
|---|---|---|---|---|
| HTTP engine | OkHttp | Darwin, Curl, WinHTTP | fetch | fetch |
| Files: `DiskCache`, file uploads and downloads, `BotConfig`, `RunState`, diff and skip logs | Yes | Yes | Yes | No |
| XML dumps (`XmlDump`, `DumpPage`) | Yes | Yes | Yes, on worker threads | From a `File` or `Blob`, on Web Workers |
| `botMain`, `TerminalPrompt`, environment variables | Yes | Yes | Yes | No |
| Tested by `./gradlew check` and CI | Yes | Yes | Yes | The npm package, in headless Chrome |

## Files and paths

A file API reads the same on every platform that has files. Reading an XML dump, for example:

=== "Kotlin"

    ```kotlin
    import com.fenakhay.kwikibot.client.model.XmlDump
    import kotlinx.io.files.Path

    fun main() {
        XmlDump.pages(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0))
            .filter { "{{col|" in it.text }
            .forEach { println(it.title) }
    }
    ```

=== "TypeScript"

    ```typescript
    import { dumpPages } from "kwikibot/dumps";

    for await (const page of dumpPages("enwiktionary-latest-pages-articles.xml.bz2", [0])) {
      if (page.text.includes("{{col|")) console.log(page.title);
    }
    ```

Paths are `kotlinx.io.files.Path` in Kotlin and strings in TypeScript. The file APIs fail in a
browser, which has no filesystem, and environment variables read as unset and a prompt reads no
answer. A browser reads a dump from a `File` or `Blob` instead, a slice at a time, so its size does
not matter: `XmlDump.flow` on a `Blob` in Kotlin, and `dumpPagesOfBlob`, `dumpSiteInfoOfBlob` and
`dumpPagesOfBlobByTitle` in TypeScript. bzip2 is decoded on Web Workers when the read is told how to
start one, each running the package's `kwikibot/worker.mjs`:

=== "TypeScript, Vite"

    ```typescript
    import { dumpPagesOfBlob } from "kwikibot/dumps";
    import KwikibotWorker from "kwikibot/worker.mjs?worker";

    const file = input.files[0];
    for await (const page of dumpPagesOfBlob(file, { createWorker: () => new KwikibotWorker() })) {
      if (page.text.includes("{{col|")) console.log(page.title);
    }
    ```

=== "TypeScript, webpack 5"

    ```typescript
    const createWorker = () => new Worker(new URL("kwikibot/worker.mjs", import.meta.url));
    for await (const page of dumpPagesOfBlob(file, { createWorker })) console.log(page.title);
    ```

Vite's production build needs `worker: { format: "es" }` in `vite.config.js`, since the package's
code is split into chunks a classic worker script cannot load. gzip, which cannot be split, is
decoded on one Web Worker. Without `createWorker`, both are decoded on the main thread a little at a
time, which keeps yielding it. A small dump already in memory can still be read from bytes, with
`XmlDump.pages` on a `Source` in Kotlin or `dumpPagesOf` in TypeScript.

## Requests from JavaScript

On JavaScript only the request timeout applies, since fetch has no connect or socket timeout. The
KDoc of each connection setting says which engines honour it.

Every request from JavaScript also carries `Api-User-Agent`, because a browser will not send a
page's own `User-Agent`. From a page on a site other than the wiki's, requests carry `origin=*`,
which MediaWiki answers as it would a logged-out reader, so logging in works on Node and from a
page on the wiki's own site.

## JavaScript bundles

The package runs in browsers through a bundler. XML dumps are read on worker threads in Node, so the
event loop stays free, but a worker can only be started from the package's own file: a bundled bot reads
dumps on the main thread. Leave `kwikibot` out of the bundle, such as with esbuild's
`--external:kwikibot`, to keep the worker threads. In a browser the bundler builds the worker itself,
from `kwikibot/worker.mjs`, as the examples above show.
