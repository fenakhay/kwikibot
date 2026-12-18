# Wikibase, SPARQL, streams and dumps

This page covers the data a bot reads beside a wiki's pages: Wikidata's entities, query results,
the live feed of changes, XML dumps, page views and revision scores.

The Kotlin examples assume a `WikiClient` named `client` and its `WikiConfig` named `config`, opened as
[Opening a wiki](opening-a-wiki.md) shows. The TypeScript ones assume a `contact` string, the URL or email
address the wiki's operators can reach you at.

## Wikibase entities

A Wikibase repository such as Wikidata is a wiki of its own. Open it, then read an entity by its id:

=== "Kotlin"

    ```kotlin
    val wikidata = client.wiki(ApiEndpoint("www.wikidata.org"))
    val douglasAdams = wikidata.wikibase().entity(EntityId("Q42")) ?: return

    println(douglasAdams.label("en"))
    val instanceOf = douglasAdams.best(EntityId("P31"))?.value
    if (instanceOf is DataValue.EntityRef) println(instanceOf.id)
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";

    const wikidata = await connect("www.wikidata.org", contact);
    const douglasAdams = await wikidata.entities.entity("Q42");

    console.log(douglasAdams?.label("en"));
    const instanceOf = douglasAdams?.bestClaim("P31")?.dataValue;
    if (instanceOf?.kind === "entity-ref") console.log(instanceOf.id);
    ```

An entity that does not exist is `null`. Items, properties, lexemes and MediaInfo arrive as one
`Entity` type (sealed in Kotlin), with statements that keep `novalue` and `somevalue` distinct. A data
value survives a round trip even when its type is one this library has never heard of, so an edit
preserves what it did not touch.

### Editing an entity

`edit` sends one `wbeditentity` that changes only what it names. Besides what it sets, it can take out one
label, description, sitelink, statement or lemma, and add or remove a single alias, without `clear`, which
would wipe everything else on the entity:

```kotlin
val group = EditGroup.random()
wikidata.wikibase().edit(EntityId("Q42")) {
    removeLabels = setOf("xx")
    addAliases = mapOf("en" to listOf("DNA"))
    removeStatements = setOf("Q42\$F078E5B3-F9A8-480E-B7AC-D97778CBBEF9")
    summary = group.tag("tidying Douglas Adams")
}
```

`EditGroup` ends each summary with the link [EditGroups](https://editgroups.toolforge.org) looks for, so
every edit of a run is listed, reviewed and undone as one batch. Give each run its own group.

A write that would clash with another entity, a sitelink already on another item or a label and
description another item has, throws `SiteLinkConflict` or `LabelConflict`. Both are still the
`WikiError.Api` they arrived as, with Wikibase's own code, and `other` names the entity in the way, usually
the one to merge with:

```kotlin
try {
    wikidata.wikibase().edit(item) { siteLinks = mapOf("enwiki" to SiteLink("enwiki", title)) }
} catch (conflict: SiteLinkConflict) {
    println("$title is already on ${conflict.other}")
}
```

### Lexemes

Lexemes are written as well as read. A new lexeme needs its lemmas, its language and its lexical
category; forms and senses are added through calls of their own:

=== "Kotlin"

    ```kotlin
    val repository = wikidata.wikibase()
    val word = repository.create(EntityId.Kind.LEXEME) {
        lemmas = mapOf("en" to "volcano")
        lexemeLanguage = EntityId("Q1860")
        lexicalCategory = EntityId("Q1084")
    }
    val plural = repository.addForm(word.id, mapOf("en" to "volcanoes"), listOf(EntityId("Q146786")))
    val sense = repository.addSense(word.id, mapOf("en" to "a vent in a planet's crust"), baseRevision = plural.revision)
    val statement = Statement(Snak.NoValue(EntityId("P5137")))
    repository.setStatement(sense.sense.id, statement, baseRevision = sense.revision)
    ```

=== "TypeScript"

    ```typescript
    import { claim, noValueSnak } from "kwikibot/wikibase";

    const repository = wikidata.entities;
    const word = await repository.create("lexeme", {
      lemmas: { en: "volcano" },
      lexemeLanguage: "Q1860",
      lexicalCategory: "Q1084",
    });
    const plural = await repository.addForm(word.id, { en: "volcanoes" }, { grammaticalFeatures: ["Q146786"] });
    const sense = await repository.addSense(word.id, { en: "a vent in a planet's crust" }, { baseRevision: plural.revision });
    const statement = claim(noValueSnak("P5137"));
    await repository.setStatement(sense.sense.id, statement, undefined, sense.revision);
    ```

Each write answers the lexeme's new revision, and each takes the revision it was computed from, so a
conflicting edit is refused as `editconflict` instead of overwriting the other. WikibaseLexeme takes no
summary for forms and senses and writes its own.

`editForm` and `editSense` set and remove representations and glosses by language, and `removeForm` and
`removeSense` answer the lexeme's new revision. A statement on a form or a sense goes through
`setStatement` with the form's or sense's id, and a new one is given an id of its own, which `wbsetclaim`
requires.

Some mistakes are refused before anything is sent: a blank lemma, representation or gloss, lexeme parts on
an item, and a new lexeme without all three of lemmas, language and lexical category. A wiki without
WikibaseLexeme raises `WikiError.Configuration.MissingExtension` in Kotlin, and rejects with
`"missing-extension"` in TypeScript.

### Constraint violations

Constraint violations are read through WikibaseQualityConstraints, by entity or by statement:

=== "Kotlin"

    ```kotlin
    val found = repository.checkConstraints(listOf(EntityId("Q42")))
    for (result in found.getValue(EntityId("Q42"))) {
        println("${result.statementId} ${result.snakProperty} ${result.status}: ${result.message}")
    }
    val allStatuses = ConstraintStatus.entries.toSet() - ConstraintStatus.UNKNOWN
    val statementId = found.getValue(EntityId("Q42")).first().statementId
    val everything = repository.checkStatementConstraints(listOf(statementId), allStatuses)
    ```

=== "TypeScript"

    ```typescript
    const found = await repository.checkConstraints(["Q42"]);
    for (const result of found.Q42 ?? []) {
      console.log(`${result.statementId} ${result.snakProperty} ${result.status}: ${result.message}`);
    }
    const statementId = found.Q42?.[0]?.statementId ?? "";
    const everything = await repository.checkStatementConstraints([statementId], {
      statuses: [
        "compliance", "violation", "warning", "suggestion", "exception",
        "not-in-scope", "deprecated", "bad-parameters", "todo",
      ],
    });
    ```

Each `ConstraintResult` says which statement and which of its snaks was checked (the main snak, a
qualifier or a reference), the constraint, and the message as plain text. By default only what is wrong is
reported: violations, warnings, suggestions and constraints with broken parameters. Every status except
`unknown` can be asked for.

The repository checks only what it has saved, so a bot checks after it saves, or checks existing data. The
answer never comes from a response cache. A wiki without the extension raises
`WikiError.Configuration.MissingExtension`, or in TypeScript rejects with `"missing-extension"`.

## SPARQL

A query service is a server of its own, separate from any wiki. Ask it for the entity ids a query binds:

=== "Kotlin"

    ```kotlin
    WikiHttpClient.create().use { http ->
        val sparql = SparqlClient(http, config.userAgent)
        val volcanoes = sparql.entityIds("SELECT ?item WHERE { ?item wdt:P31 wd:Q8072 } LIMIT 10")
    }
    ```

=== "TypeScript"

    ```typescript
    import { sparqlClient } from "kwikibot/sparql";

    const sparql = sparqlClient(contact);
    const volcanoes = await sparql.entityIds("SELECT ?item WHERE { ?item wdt:P31 wd:Q8072 } LIMIT 10");
    sparql.close();
    ```

`select` answers the rows themselves, and in TypeScript `sparql(query, contact)` does that in one
call. SPARQL runs against the Wikidata Query Service unless told otherwise, or any other endpoint. Commons'
needs an OAuth token:

=== "Kotlin"

    ```kotlin
    val commons = SparqlClient(http, config.userAgent, SparqlClient.COMMONS, SparqlAuth.wcqs(token))
    ```

=== "TypeScript"

    ```typescript
    import { COMMONS_QUERY_SERVICE, sparqlAuthWcqs, sparqlClient } from "kwikibot/sparql";

    const commons = sparqlClient(contact, {
      endpoint: COMMONS_QUERY_SERVICE,
      auth: sparqlAuthWcqs(token),
    });
    ```

## Event streams

EventStreams is the live feed of changes across Wikimedia's wikis. A listener filters it for what it
wants:

=== "Kotlin"

    ```kotlin
    WikiHttpClient.create().use { http ->
        EventStreams(http, config.userAgent).recentChanges()
            .filter { it.wiki == "enwiktionary" }
            .take(5)
            .collect { println(it.title) }
    }
    ```

=== "TypeScript"

    ```typescript
    import { eventStreams } from "kwikibot/events";

    const streams = eventStreams(contact);
    let seen = 0;
    for await (const event of streams.recentChanges()) {
      if (event.wiki !== "enwiktionary") continue;
      console.log(event.title);
      if (++seen === 5) break;
    }
    streams.close();
    ```

Each event carries an `offset`. Passed back as `since`, it lets a listener that restarts carry on where
it stopped. `pageCreations` and `events` read the page creation stream and any other stream by name.

## PetScan and PagePile

PetScan and PagePile are page sources, for the working lists editors assemble by hand. A bot run reads its
pages from one as from any other source (see [Writing a bot](writing-a-bot.md)):

=== "Kotlin"

    ```kotlin
    val pile = ExternalSources.pagePile("12345", http, config.userAgent)
    ```

=== "TypeScript"

    ```typescript
    import { pagePileSource } from "kwikibot/sparql";

    const pile = pagePileSource("12345", contact);
    ```

`ExternalSources.petScan` in Kotlin, and `petScanSource` and `petScanSavedSource` in TypeScript, take a
PetScan query or the id of a saved one.

## XML dumps

A dump holds every page of a wiki, so a bot that looks at all of them reads the dump instead of asking the
wiki.

### Getting a dump

`WikimediaDumps` finds what Wikimedia publishes, and `DumpCache` downloads it once and keeps it:

=== "Kotlin"

    ```kotlin
    val dumps = WikimediaDumps(WikiHttpClient.create(), userAgent)
    val dump = DumpCache.default()!!.fetchLatest("enwiktionary", dumps)

    dump.flow(namespaces = setOf(0)).collect { page -> println(page.title) }
    ```

=== "TypeScript"

    ```typescript
    import { fetchDump } from "kwikibot/dumps";

    const dump = await fetchDump("enwiktionary", { contact });
    for await (const page of dump.pages([0])) console.log(page.title);
    ```

`DumpSet` says which dump. The content exports are `DumpSet.Export.CURRENT`, every page's current revision
(the default), and `HISTORY`, every revision. The legacy dumps that carry on after January 2027 are
`DumpSet.Legacy.ARTICLES`, the content namespaces only, and `MULTISTREAM`, the same with an index that
`CachedDump.lookup` finds pages by title in without reading the rest. In TypeScript the set is `"current"`,
`"history"`, `"articles"` or `"multistream"`, and a multistream dump's `pagesByTitle` and `pagesById` use
its index.

A release counts only once Wikimedia has finished it: a content export appears about a week after the 1st of
its month. Each file is checked against the sum the dump server gives, SHA-256 or SHA-1, before it is moved
into place. A download cut short resumes where it stopped, at most three connections at a time as Wikimedia
asks. `mirror` downloads the files from a mirror while their sums still come from Wikimedia.

The cache keeps releases where the server does, under `KWIKIBOT_DUMP_CACHE`, or else `kwikibot/dumps` in
`XDG_CACHE_HOME`, `LOCALAPPDATA` or `~/.cache`. `verify` re-hashes a release, `prune` keeps the newest of each
and can cap the total size, and `remove` deletes one. On Toolforge the cache reads `/public/dumps` where it is
and downloads nothing that is there.

In TypeScript, on Node only, `dumpDates` and `latestDump` ask the dump server what it has, `fetchDump`
downloads a release with `set`, `date`, `mirror`, `connections`, `cache` and `onProgress` as options,
`findDump` and `cachedDumps` look on disk without downloading, and `pruneDumps` takes `keep`, `maxBytes` and
`dryRun`. A `CachedDump` reads its pages with `pages`, and has `verify` and `remove`.

### Reading a dump

Plain, gzip and bzip2 dumps are read alike:

=== "Kotlin"

    ```kotlin
    XmlDump.pages(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0))
        .filter { "{{col|" in it.text }
        .forEach { println(it.title) }
    ```

=== "TypeScript"

    ```typescript
    import { dumpPages } from "kwikibot/dumps";

    for await (const page of dumpPages("enwiktionary-latest-pages-articles.xml.bz2", [0])) {
      if (page.text.includes("{{col|")) console.log(page.title);
    }
    ```

In Kotlin, `XmlDump.pages` streams the dump as a `Sequence` of pages on one thread, `XmlDump.flow` as a
`Flow` in the dump's order on every core, and `XmlDump.scan` fastest of all, handing out pages in no order:

=== "Kotlin"

    ```kotlin
    XmlDump.scan(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0)) { page ->
        if ("{{col|" in page.text) matches.add(page.title)
    }
    ```

=== "TypeScript"

    ```typescript
    import { scanDump } from "kwikibot/dumps";

    const matches: string[] = [];
    await scanDump("enwiktionary-latest-pages-articles.xml.bz2", (page) => {
      if (page.text.includes("{{col|")) matches.push(page.title);
    }, [0]);
    ```

bzip2 is decoded block by block on every thread, with or without a multistream index. gzip has no
boundaries to split on, so its decompression takes one thread and only the parsing shares out. In Node,
`dumpPages` and `scanDump` decode bzip2 on worker threads, so the event loop stays free; their last argument
is the number of workers. A bundled bot and a browser read dumps on the main thread, as
[Platforms](../getting-started/platforms.md#javascript-bundles) explains.

A truncated or corrupt dump throws `DumpFormatException` after yielding every whole page before the damage.
In TypeScript, `describeError` gives that error the kind `"dump-format"`.

## Page views

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";
    import { pageviews } from "kwikibot/services";

    const views = pageviews(contact);
    const january = new Date("2024-01-01T00:00:00Z");
    const end = new Date("2024-01-31T00:00:00Z");

    const einstein = await views.perArticle("en.wikipedia", "Albert Einstein", january, end);
    console.log(einstein.reduce((sum, day) => sum + day.views, 0));

    const wikipedia = await connect("en.wikipedia.org", contact);
    const volcanoes: string[] = [];
    for await (const title of wikipedia.categoryMembers("Stratovolcanoes")) {
      volcanoes.push(title);
      if (volcanoes.length === 50) break;
    }
    const total = (counts: { views: number }[]) => counts.reduce((sum, count) => sum + count.views, 0);
    const pages = await views.ofPages(wikipedia, volcanoes, january, end, { granularity: "monthly" });
    pages
      .sort((a, b) => total(b.counts) - total(a.counts))
      .slice(0, 10)
      .forEach((page) => console.log(`${page.title}: ${total(page.counts)}`));

    for (const top of (await views.top("en.wikipedia", january)).slice(0, 5)) {
      console.log(`${top.rank}. ${top.title}`);
    }
    views.close();
    wikipedia.close();
    ```

`Pageviews` reads the Wikimedia REST API's pageviews: a page's views by day or month with `perArticle`, a
whole project's by hour, day or month with `aggregate`, and a project's most read pages of a day or a month
with `top`. It counts people unless `agent` says otherwise. The counts start in July 2015
(`Pageviews.FIRST_DAY`, or `firstDay` in TypeScript), and cover Wikimedia's wikis only. A page or a period
with no data is an empty list.

`wiki.pageviews` in Kotlin, and `ofPages` in TypeScript, count a wiki's own pages under the project its
server names, `en.wikipedia` for `en.wikipedia.org`. Any other wiki is refused before anything is sent,
since the API would answer that it has no data.

A page is one request, so ranking a category of five thousand pages is five thousand requests. In Kotlin,
`wiki.pageviews` asks four at a time, within the client's own limit on requests in flight (three by
default), and waits out a `429` or a `5xx` as its `RetryPolicy` says, `Retry-After` included. For many
pages, a client of its own with a lower limit paces it further.

## Revision scores

LiftWing is Wikimedia's machine-learning service, which replaced ORES. This bot watches English
Wikipedia's edits and prints the ones the `damaging` model is most sure of:

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { eventStreams } from "kwikibot/events";
    import { liftWing } from "kwikibot/services";

    const liftWing = liftWing(contact);
    const streams = eventStreams(contact);

    for await (const event of streams.recentChanges()) {
      if (!event.matches("enwiki", [0]) || event.type !== "edit" || event.isBot) continue;
      const revision = event.revisionId;
      if (revision == null) continue;
      const damaging = (await liftWing.damaging("enwiki", revision)).score;
      if (damaging != null && damaging.trueProbability > 0.9) {
        console.log(`${event.title} may be damaging: ${revision}`);
      }
    }
    ```

`damaging` and `goodfaith` answer for the 33 wikis with those models, `revertRisk` for any Wikipedia
(language-agnostic unless `RevertRiskModel.MULTILINGUAL`, or `"multilingual"`, is asked for), and
`articleQuality` and `draftQuality` where a wiki has them. `predict(model, body)` answers any other
model's JSON as it is.

Every score is advisory, a classifier's guess from what editors did before, so a bot that acts on one
should use a cautious threshold and leave the last word to a person.

A revision LiftWing cannot score (deleted, hidden, missing, or for revert risk the first of its page) is a
`LiftWingResult.Unscorable` saying why; in TypeScript the result's `unscorable` is set instead of its
`score`. A model or wiki LiftWing does not have throws `WikiError.Api` with the code `nosuchmodel`, or in
TypeScript rejects.

A wiki's own revisions are scored a few at a time, under the prefix and language its site information
gives, and any wiki that is not Wikimedia's is refused before anything is sent:

=== "Kotlin"

    ```kotlin
    val wikipedia = client.wiki(ApiEndpoint("en.wikipedia.org"))
    wikipedia.revertRisk(liftWing, listOf(RevisionId(1383620073))).forEach { (revision, result) ->
        when (result) {
            is LiftWingResult.Scored -> println("$revision: ${result.score.probability}")
            is LiftWingResult.Unscorable -> println("$revision: ${result.reason}")
        }
    }
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";

    const wikipedia = await connect("en.wikipedia.org", contact);
    for (const result of await liftWing.revertRiskOf(wikipedia, [1383620073])) {
      console.log(`${result.revision}: ${result.score?.probability ?? result.unscorable?.reason}`);
    }
    ```

Without a token, LiftWing allows 50,000 requests an hour and 15 a second, counted by address or user agent.
An OAuth 2.0 access token doubles the hourly limit and raises the other to 100 a second. In Kotlin, pass it
as `LiftWing(http, userAgent, authorization = { token })`, on a client of its own; in TypeScript, as
`liftWing(contact, { accessToken: token })`. A `429` or a `5xx` is waited out as the `RetryPolicy`
says, `Retry-After` included.
