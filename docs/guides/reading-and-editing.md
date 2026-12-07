# Reading and editing

Once a wiki is open ([Opening a wiki](opening-a-wiki.md)), its pages are read and saved through
`wiki.pages` in Kotlin and `wiki.pagesService` in TypeScript. Listings, files, accounts and what the
wiki supports each have a service of their own, covered below.

## Reading a page

=== "Kotlin"

    ```kotlin
    val page = wiki.pages.content(wiki.ref("volcano"))
    println(page?.text)
    ```

=== "TypeScript"

    ```typescript
    const page = await wiki.page("volcano");
    console.log(page?.text);
    ```

A page that does not exist is `null`. A page holds its text and the revision that text is, which
an edit passes back so the wiki can tell whether the page changed in between. In TypeScript
`wiki.page(title)` is the same call as `wiki.pagesService.content(title)`, and `page.wikitext()`
parses the text.

## Editing a page

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    const page = await wiki.page("volcano");
    if (page) {
      const updated = page
        .wikitext()
        .mapTemplates("col", (template) => template.withParameter("title", "terms derived from volcano"));

      const result = await wiki.pagesService.edit(page.title, {
        text: updated.toString(),
        summary: "titling the derived terms",
        baseRevision: page.revision,
      });

      switch (result.status) {
        case "saved":
          console.log(`saved as ${result.revision}`);
          break;
        case "unchanged":
          console.log("already done");
          break;
        default:
          console.log(`refused (${result.status}): ${result.detail}`);
      }
    }
    ```

The diff on the wiki is the parameter that changed and nothing else, since the parser writes back
every untouched part of the page as it was ([Wikitext](wikitext.md)). `baseRevision` is what lets the
wiki refuse the save if somebody else edited the page since it was read; without it, the later edit
silently wins.

`wiki.edit(title, text, summary, baseRevision)` in TypeScript is a shorter form of the same save for
the common case. The full form also takes `minor`, `bot`, `appendText`, `prependText`, `noCreate`,
`createOnly`, `tags` and the watchlist settings.

### Refusals and errors

Every refusal a wiki can return is a case of `EditOutcome.Refused`, returned from `edit` and never
thrown: `Conflict`, `Protected`, `Filtered`, `RateLimited`, `CaptchaRequired`, `PermissionDenied`,
`PageStateChanged` and `Rejected`, each saying whether trying again could help. In TypeScript the
refusal is the `status` of the `EditResult`: `"conflict"`, `"protected"`, `"filtered"`,
`"rate-limited"`, `"captcha"`, `"permission-denied"`, `"page-changed"` or `"rejected"`, with
`isRetryable` saying whether trying again could help.

Failures that are not about the edit, such as a wiki that cannot be reached, are a sealed
`WikiError` in Kotlin, and reject the promise in TypeScript.

### Sections and other page actions

`section = "new"` leaves a message on a talk page:

=== "Kotlin"

    ```kotlin
    wiki.pages.edit(wiki.ref("User talk:Example")) {
        section = "new"
        sectionTitle = "Your bot request"
        text = "It has been approved. ~~~~"
        summary = "approved"
    }
    ```

=== "TypeScript"

    ```typescript
    await wiki.pagesService.edit("User talk:Example", {
      section: "new",
      sectionTitle: "Your bot request",
      text: "It has been approved. ~~~~",
      summary: "approved",
    });
    ```

The pages service also moves, deletes, undeletes, protects, rolls back, undoes, purges and watches.
`testActions` asks whether an edit would be allowed before one is computed, and on a wiki with
pending changes, `wiki.extensions.flagged(refs)` says whether an edit is live or queued.

## Listings

=== "Kotlin"

    ```kotlin
    wiki.lists.categoryMembers(wiki.ref("Category:English lemmas"), namespaces = setOf(Namespace.MAIN))
        .take(10)
        .collect { println(it.title) }
    ```

=== "TypeScript"

    ```typescript
    import { NAMESPACE_MAIN } from "kwikibot/titles";

    let seen = 0;
    for await (const title of wiki.lists.categoryMembers("English lemmas", { namespaces: [NAMESPACE_MAIN] })) {
      console.log(title);
      if (++seen === 10) break;
    }
    ```

Category members, backlinks, transclusions, links, search, prefix search, all pages, special
pages, watchlists, contributions, recent changes, logs and page histories are all cold `Flow`s in
Kotlin and async iterables in TypeScript. They fetch the next batch only when collection asks for it,
so `take(10)`, or a `break` after ten, costs one request.

A listing's own parameters, such as `namespaces` and `startSortKey`, filter on the wiki. Filters
that compose on top of any listing filter what arrives instead, so a narrow filter can page through
a whole category before it finds ten:

=== "Kotlin"

    ```kotlin
    wiki.lists.categoryMembers(wiki.ref("Category:English lemmas"))
        .inNamespaces(setOf(Namespace.MAIN))
        .titleMatching(Regex("^vol"))
        .take(10)
        .collect { println(it.title) }
    ```

=== "TypeScript"

    ```typescript
    import { NAMESPACE_MAIN } from "kwikibot/titles";

    const lemmas = kwikibot
      .pageSourceFrom((w) => w.lists.categoryMembers("English lemmas"))
      .inNamespaces([NAMESPACE_MAIN])
      .titleMatching(/^vol/);

    for await (const title of lemmas.pages(wiki)) {
      console.log(title);
    }
    ```

In Kotlin, `inNamespaces`, `titleMatching`, `subpageDepthAtMost`, `distinctPages`, `intersect` and
`excluding` are extension functions on a `Flow` of pages, in `com.fenakhay.kwikibot.bot.source`. In
TypeScript they are methods of a `PageSource`, which `pageSourceFrom` or `pageSourceOf` makes from a
listing, and `pages(wiki)` walks. `intersect` and `excluding` read their second listing in full
before the first.

## Files

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    const target = "File:Volcano.jpg";
    const uploaded = await wiki.files.upload("volcano.jpg", target, { comment: "a volcano", text: "== Summary ==" });
    const fetched = await wiki.files.uploadFromUrl("https://photos.example.org/volcano.jpg", target, { comment: "a volcano" });

    for (const outcome of [uploaded, fetched]) {
      switch (outcome.kind) {
        case "uploaded":
          console.log(`uploaded as ${outcome.title}`);
          break;
        case "warned":
          if (!outcome.isDuplicateOnly && outcome.fileKey) await wiki.files.publishStashed(outcome.fileKey, target);
          break;
        case "refused":
          console.log(`refused: ${outcome.detail}`);
          break;
      }
    }
    ```

`upload` sends a large file in chunks, and one whose answer is lost carries on where it stopped.
`uploadFromUrl` has the wiki fetch the file itself, which it does only with `$wgAllowCopyUploads` on,
from a host in `$wgCopyUploadsDomains`, for an account with the `upload_by_url` right. Each of those
missing is an error, thrown or rejected, since no file would fare differently.

Either way a warning is an outcome: the file waits under its `fileKey`, and `publishStashed`
publishes it without sending it again. `info`, `usage`, `globalUsage`, `duplicatesOf` and `download`
read what is there.

!!! note "Node only"
    In TypeScript, `upload` and `download` read and write the filesystem, so they work in Node and
    reject in a browser. `uploadFromUrl` works in a browser too, since no file passes through it.

## Accounts

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    const refused = await wiki.users.setPreferences({ "userjs-mybot-last-run": "2026-11-04", rclimit: "500" });
    const lastRun = (await wiki.users.preferences())["userjs-mybot-last-run"];
    const drift = (await wiki.meta.serverTime()).getTime() - Date.now();

    const sent = await wiki.users.email("Example", "Your bot request", "It has been approved.");
    if (sent.kind === "sent") console.log("sent");
    else console.log(`not sent: ${sent.kind}`);

    const global = await wiki.extensions.globalUser("Example");
    console.log(`${global?.home}: ${global?.editCount} edits`);
    ```

`setPreferences` answers with the preferences the wiki refused, since MediaWiki saves the rest and
only warns about those. `null` puts one back to its default, and `resetPreferences` puts back a whole
kind.

`email` sends a real email from the account to a person, so it is paced as a write, and wikis
rate-limit it. An account that cannot be emailed is an outcome, and a sender who may not send is an
error.

`serverTime` is the wiki's clock, asked for every time. `globalUser` reads a CentralAuth account, or
`null` when there is none. It lists the account's local accounts only when `MERGED` or `UNATTACHED`
(`"merged"` or `"unattached"` in TypeScript) is asked for, since an account that has been around for
years has hundreds.

## Knowing what a wiki supports

A bot that needs a right, an extension or a MediaWiki version can check at the start of a run, so
it fails there instead of halfway through:

=== "Kotlin"

    ```kotlin
    wiki.requireVersion(MediaWikiVersion.parse("1.44.0"))
    wiki.requireExtension(ExtensionService.ABUSE_FILTER)
    wiki.requireRight("abusefilter-log")

    val types = wiki.paramInfo.values("query+categorymembers", "type")

    wiki.extensions.abuseLog(filters = setOf("12", "global-12"))
        .take(20)
        .collect { println("${it.filterId} ${it.user} ${it.page} ${it.action} ${it.result}") }
    ```

=== "TypeScript"

    ```typescript
    wiki.requireVersion("1.44.0");
    wiki.requireExtension(wiki.extensions.abuseFilter);
    await wiki.requireRight("abusefilter-log");

    const types = await wiki.paramInfo.values("query+categorymembers", "type");

    let seen = 0;
    for await (const entry of wiki.extensions.abuseLog({ filters: ["12", "global-12"] })) {
      console.log(entry.filterId, entry.user, entry.page, entry.action, entry.result);
      if (++seen === 20) break;
    }
    ```

`wiki.paramInfo` reads the wiki's own description of its API: the limits an account gets, the
values a parameter takes, and which of those are deprecated. That is how a renamed value goes out
under the new name to a wiki that knows it and under the old name to one that does not.

The extension services (GeoData, PageImages, TextExtracts, Linter, Echo, Thanks, FlaggedRevs,
AbuseFilter, PageTriage, ProofreadPage, CentralAuth and the rest) refuse when their extension is
absent.

`abuseLog` reads what AbuseFilter's filters caught, by filter (a global one as `global-12`), by
account, page and time: which filter, who, what they tried and what the filter did. What the account
may not see of an entry is `null`. `AbuseLogProperty.DETAILS` (`"details"` in TypeScript), every
variable the filter saw, needs `abusefilter-log-detail`, and an account without it is told so as
`WikiError.Auth.MissingRight`.
