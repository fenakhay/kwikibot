# kwikibot-benchmarks

Benchmarks for the wikitext parser, run over real page text rather than over examples chosen to
flatter it, on the JVM through JMH and natively on macOS through kotlinx-benchmark's own harness.
The same suites run on both, so the two can be set side by side. The dump suites also run on Node,
through benchmark.js, which is the harness there that waits on a promise. This module is not published, and
it does not run as part of `build`.

```bash
./gradlew :kwikibot-benchmarks:jvmQuickBenchmark
./gradlew :kwikibot-benchmarks:macosArm64QuickBenchmark
```

Roughly a minute each. Accurate enough to notice that something is wrong, so use one while working.

```bash
./gradlew :kwikibot-benchmarks:jvmBenchmark
./gradlew :kwikibot-benchmarks:macosArm64Benchmark
```

About four minutes each, five measured iterations after three warmups. These are the numbers worth
quoting. Run them one after the other rather than as `benchmark`, which runs both, so neither
competes with the other for the machine. The macOS one needs a Mac; its reports land next to the
JVM's, in `build/reports/benchmarks/main`, as `macosArm64.json`.

## Comparing two runs

`baseline.json` is a committed `jvmBenchmark` report, and comparing against it is the point of
the suite:

```bash
./gradlew :kwikibot-benchmarks:compareToBaseline
```

That runs `jvmBenchmark`, prints the difference, and fails the build if anything got slower by
more than its error bars. To compare two reports you already have:

```bash
./gradlew :kwikibot-benchmarks:compareFiles -Pbefore=old.json -Pafter=new.json
```

To move the baseline forward, once a change is understood and wanted:

```bash
./gradlew :kwikibot-benchmarks:recordBaseline
```

The report names the JVM it ran by its path, which says whose machine it was and where the JDK is
installed, so a recorded baseline names it `$JAVA_HOME/bin/java` instead. `jdkVersion`, `vmName`
and `vmVersion` still say which JVM it was.

**A baseline is only comparable to a run from the same machine.** These are laptop numbers, and a
comparison against a baseline recorded somewhere else measures the hardware instead of the code.
If the machine has changed, re-record before comparing.

## What is measured

The corpus is the 230 pages in `roundtrip-pages.json.gz`, the same ones the round-trip test
replays, drawn at random from en.wiktionary (entries and templates), en/fr/de/ja.wikipedia and
Commons. 764,000 characters in all. One operation is a pass over the whole of it, so divide to get
a rate.

`parseLargePages` reads a second corpus, `corpus/large-pages.json.gz`: eight pages of a quarter of a
megabyte each, 1.95M characters, recorded by `:kwikibot-tools:wikitextLargePageDump`. The
round-trip corpus skips anything over 80KB and its largest page is 38KB, so nothing in it
exercises the parser at the size a long article reaches. These pages are only ever timed. Checking
that the parser is correct is the other corpus's job.

| Suite | What it times |
|---|---|
| `ParserBenchmark` | Parsing, serializing, and the two together, split so a regression can be attributed to one of them. Short and long pages are timed separately, since a category walk feels the per-page cost and an article feels the per-character one |
| `QueryBenchmark` | Questions asked of a page that is already parsed: templates, links, headings, the section tree, visible text. Parsing happens in setup, so what these time is the query |
| `PathologicalBenchmark` | Input that invites backtracking, including the shape that once took the parser from linear to exponential on a real page. If these ever stop returning rather than merely getting slower, that bug is back |
| `DumpBenchmark` | Reading an XML dump made from the corpus, about nine thousand pages: on the calling thread, as the latest or the first revision, on one worker and on four, a history dump of five revisions a page read as its latest or as every revision, and a full dump with every field a real one has (timestamps, contributors, comments, hashes, escaped quotes, and on one page in a hundred numeric references or deleted text). Run on its own with `./gradlew :kwikibot-benchmarks:jvmDumpsBenchmark`, `macosArm64DumpsBenchmark` or `jsDumpsBenchmark` |
| `CompressedDumpBenchmark` | The same dump as gzip and as bzip2, on one thread and on four, and gzip in order on four. The JVM compresses the dump, having the compressors, so the other platforms' runs first run `writeDumps` on it |

They are kept apart because they fail in different ways, and one number covering all of them would
hide which of them moved.
