# Writing a bot

A bot run takes pages from a source, hands each one to a function you write, the transform, and saves
what the transform gives back. kwikibot runs it for you: it reads ahead, writes one page at a time, checks a
stop page, honours `{{bots}}` and `{{nobots}}`, and reports what happened to every page.

## A first run

This run finds every page that uses `{{old}}` and changes the call to `{{new}}`:

=== "Kotlin"

    ```kotlin
    val report = wiki.botRun(wiki.stopPage()) {
        source(wiki.lists.transclusions(wiki.ref("Template:old")))
        transform { page -> Edit(page.text.replace("{{old}}", "{{new}}"), "{{old}} → {{new}}") }
    }
    println(report)
    ```

=== "TypeScript"

    ```typescript
    import { parsePageSource } from "kwikibot/bot";

    const report = await wiki.botRun({
      source: parsePageSource("transcludes:Template:old"),
      transform: (page) => ({ text: page.text.replaceAll("{{old}}", "{{new}}"), summary: "{{old}} → {{new}}" }),
      stopPolicy: wiki.stopPage(),
    });
    console.log(report.toString());
    ```

Nothing is saved yet. A run computes its edits without sending them until `dryRun = false` (`dryRun: false`
in TypeScript), so a new bot shows you what it would do before it touches a page. The report counts the
pages that would change, those left alone, and those the wiki refused or that failed.

`wiki.stopPage()` is the stop policy, `User:<account>/Stop` unless you name another page. A saving run
goes on only while that page says `false`. Before saving on a Wikimedia wiki, read
[Running on Wikimedia wikis](wikimedia.md).

## The transform

The transform returns an edit, or `null` to leave the page alone, which is the normal answer: most pages a
bot looks at need nothing done. `skip(reason)` (`skipPage(reason)` in TypeScript) also leaves it alone, with
a reason that `onOutcome` and the skip log receive and the report counts.

This bot parses each page, skips the ones with no `{{old}}` left, renames the template, and prints the diff
of each edit it would make:

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { parse, skipPage } from "kwikibot";
    import { parsePageSource, stopPolicyOnPage } from "kwikibot/bot";
    import { createTemplate, unifiedDiff } from "kwikibot/wikitext";

    const report = await wiki.botRun({
      source: parsePageSource("transcludes:Template:old"),
      transform: (page) => {
        const code = parse(page.text);
        if (code.templates("old").length === 0) skipPage("no {{old}} left");
        const renamed = code.mapTemplates("old", (template) => createTemplate(parse("new"), template.parameters));
        return { text: renamed.toString(), summary: "old → new" };
      },
      stopPolicy: stopPolicyOnPage(wiki, "User:MyBot/Stop"),
      onOutcome: (outcome) => {
        if (outcome.kind === "pending" && outcome.edit != null) {
          console.log(unifiedDiff(outcome.before ?? "", outcome.edit.text, outcome.title));
        }
      },
    });

    console.log(`${report.pending} pages would change, ${report.skipped} skipped`);
    ```

`botRun` reads ahead with bounded concurrency, so the transform of several pages can be under way at once.
In Kotlin it runs on `Dispatchers.Default`, so anything the transform shares needs its own protection. An
exception from the transform, other than a `WikiError`, ends the run; in TypeScript, anything it throws other
than `skipPage` stops the run, which rejects with that error.

## Stop pages and exclusion

A saving run checks the stop policy before it starts and before every save, and fails closed.
`StopPolicy.page` (`stopPolicyOnPage` in TypeScript) lets the bot go on only while the page says `false`, so
create the page with that text before the first saving run: a missing or empty page stops the bot. A dry run
does not read it.

`StopPolicy.newMessages`, or `wiki.stopOnMessages()`, stops the run when the bot's talk page has a message
it has not seen, as many wikis ask of a bot. Join it with the stop page, `StopPolicy.allOf(wiki.stopPage(),
wiki.stopOnMessages())`, or pass `--stop-on-message`. Any message counts, a newsletter as much as a complaint,
and the bot runs again once its talk page has been read as the bot's own account.

`skipEditedWithin` leaves alone a page whose last edit is more recent than it, so the bot does not step into
an edit war or undo someone still writing, and `skipLastEditedBy` one last edited by an account it names,
such as the bot itself. Both read the revision the run reads anyway, and their flags are
`--skip-edited-within 1h` and `--skip-last-editor NAME`.

With an exclusion policy, a page whose `{{bots}}` or `{{nobots}}` excludes the bot is skipped before the
transform runs. `wiki.botRun` honours them as the logged-in account in both languages, which the example
above spells out: set `exclusionPolicy` to another bot's name to check as that bot, or to `null` to opt out.
Only the deprecated Kotlin `botRun` without a stop policy, and the npm package's simpler `wiki.run`, ignore
them.

## Running over a dump

A bot that looks at every page of a wiki reads a dump rather than asking the wiki for each page. Get one with
`kwikibot dump get`, or `DumpCache.fetchLatest` in Kotlin (see
[Wikibase, SPARQL, streams and dumps](wikibase-and-data.md#getting-a-dump)), then name it as the run's source:

```kotlin
val dump = DumpCache.default()!!.fetchLatest("enwiktionary", dumps)

wiki.botRun(wiki.stopPage()) {
    source(PageSource.dump(dump, namespaces = setOf(0)), wiki)
    transform { page -> /* … */ }
}
```

On the command line the same is the `wikidump:` source: `wikidump:@0` is the newest current dump of the wiki
the bot runs on, `wikidump:enwiktionary/articles/2026-11-01@0,14` names the wiki, the set and the date. It
reads what is on disk and never downloads. `dump:` takes a release's directory as well as a file, laid out as
the dump server keeps it, such as a mirror's copy:
`dump:/public/dumps/public/other/mediawiki_content_current/enwiktionary/2026-11-01/xml/bzip2@0`.

A dry run works on the dump's text alone. A run that saves decides from the dump first: a page the transform
would leave alone is left alone without a request, and only a page it would change is read from the wiki, has
the transform run again on that text, and is saved if the edit still applies. Over a whole wiki that is the
difference between reading every page and reading the few to edit. Set `recheckEveryPage = true` for a bot
whose decision depends on more than the page's own text.

A run with a state and no version of its own keeps its state under the dump's release, such as
`enwiktionary-current-2026-11-01`: running it again on the same dump resumes, and next month's dump starts
afresh.

## A simpler run in TypeScript

The npm package also has `wiki.run`, for a bot that has a list of titles and only needs to change their
text. It takes the titles, an edit summary and a transform that returns the page's new text, or `null` to
leave the page alone, and may return a promise of either:

```typescript
import { BotPassword, connect, parse } from "kwikibot";

const contact = "https://en.wikipedia.org/wiki/User:MyBot";
const login = new BotPassword("MyBot", "task", process.env.MYBOT_PASSWORD ?? "");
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

The run above only computes its edits; `true` as the fourth argument saves them. The fifth argument hears
each change. A page the wiki refuses is a problem in the report. A transform that throws, or returns
anything but text or `null`, stops the run, and its promise rejects with that error.

The sixth argument is a stop page, which has to say `false` for the run to save; a saving run without one
logs a warning. The seventh, `maxEdits`, caps what the run saves. `run` does not check `{{nobots}}`, so a
transform that should respect it returns `null` when `code.templates("nobots").length` is not zero. To run
over a listing, collect it into an array first, with `Array.fromAsync`. For a page source, resumable state,
reports and exclusion, use `wiki.botRun` as in the rest of this page.

## A command-line bot

`botMain` turns a run into a program: it reads the common flags and `kwikibot.toml`, logs in, and hands
your code the wiki, the flags and the rest of the command line.

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { botMain } from "kwikibot";
    import { parsePageSources } from "kwikibot/bot";

    botMain(process.argv.slice(2), async (start) => {
      const wiki = start.wiki;
      const log = start.options.runLog(wiki);
      const report = await wiki.botRun({
        source: parsePageSources(start.arguments),
        transform: (page) => ({ text: page.text.replaceAll("{{old", "{{new"), summary: "old → new" }),
        common: start.options,
        config: start.config,
        onOutcome: (outcome) => log.record(outcome),
      });
      return report.clean && !report.stopped ? 0 : 1;
    });
    ```

Run it with page sources and flags. Without `--save` it is a dry run that writes the diffs and skips to
the logs:

```bash
oldtonew transcludes:Template:old --diff-log diffs.log --skip-log skips.jsonl
oldtonew transcludes:Template:old --save --limit 20 --stop-page User:MyBot/Stop
```

`botMain` needs a `kwikibot.toml`, and logs in as the account its `[login]` or `[oauth]` names, also for a
dry run, unless `botMain(args, anonymous = true)` (`botMain(args, block, true)` in TypeScript) allows
reading without one. With this file, the bot password is read from `KWIKIBOT_PASSWORD`:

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

### Flags and page sources

`botMain` reads the common flags (`--save`, `--limit`, `--stop-page`, `--diff-log`, `--skip-log`, `--state`,
`--resume`, `--retry-failures`, `--state-version`, `--trial`, `--report`, `--ask`, `--read-delay`,
`--write-delay` and the rest) and hands everything else to the bot as `arguments`, unchecked, so a mistyped
flag reaches the bot as an argument and raises no error. `options.applyTo(this, wiki)` in Kotlin, and `common` in
TypeScript, apply the flags to the run: whether it saves, how far it goes, its stop page, its state and its
report. `config.applyTo(this)`, and `config`, apply the `[run]` section of `kwikibot.toml`.

Page sources are the bot's to read: `PageSourceSpec.parseAll` (`parsePageSources` in TypeScript) takes
`cat:English lemmas`, `transcludes:Template:old`, `page:volcano`, `search:…`, `file:titles.txt`,
`dump:path.xml.bz2@0`, `wikidump:@0` and the rest, and `options.runLog(wiki)` writes the diff and skip logs the flags name.
A special page's source can be capped after an `@`: `special:Wantedcategories@5000` lists its first 5,000 pages.

A form that sets the flags rather than a command line checks them with a `CommonOptionsDraft`: `problems()`
says, option by option and without naming a flag, what is missing or wrong, and `toOptions()` makes the
options once nothing is.

### Starting and exit status

`botMain` refuses `--save` unless the account is in the bot group or `--trial` says the run is a trial,
says on standard error which account it runs as, and exits with the status the block returns. When the bot
cannot start, the reason is one line on standard error and the status is 1, or 2 for a common flag with a
missing or bad value. In TypeScript a failure the block lets through is printed and also ends with status 1.

There is no command base class to subclass, because how a program starts is the program's own business.
`botMain` is one way to assemble the pieces; `CommonOptions.parse`, `PageSourceSpec`, `RunLog`, `Progress`
and `reportTo` are there for a bot that wants its own (`parseCommonOptions`, `parsePageSource`,
`createRunLog`, `createProgress` and `reportTo` in TypeScript). The
[example bot](https://github.com/fenakhay/kwikibot/tree/main/examples/compounds-not-linked) runs on
en.wiktionary and assembles its run itself, without `botMain`, in one file.

### Asking before each save

`--save --ask` shows each edit's diff and asks before saving it: `y` saves, `n` skips the page, `a` saves it
and the rest without asking, `e` opens it in `$VISUAL` or `$EDITOR` to change it first, and `q` stops the
run, as does closing standard input. A changed edit passes the edit guards again. A TypeScript bot gets
this from the flag when it passes `common`, in Node.

In Kotlin, `review = AskEachEdit(namespaces = wiki.namespaces)::review` does the same in code, and `review`
can be any `suspend (PageContent, Edit) -> EditDecision`: `Save`, `Changed(edit)`, `Skip` or `Stop`.

!!! note "Kotlin only"
    The npm package has no `review` option or `AskEachEdit`; it is available from Kotlin.

## A bot script

A one-off bot needs no Gradle project. `kwikibot init-script` writes `bot.bot.kts`, and `kwikibot run`
runs it:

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

!!! note "Kotlin only"
    Bot scripts are Kotlin scripts, compiled by `kwikibot-scripting`. The npm package does not include them;
    a TypeScript bot uses [`botMain`](#a-command-line-bot).

`bot { }` is `botMain`: it reads the common flags and `kwikibot.toml`, logs in, and exits with the status the
block returns. Everything after the script on the command line goes to it. The run builder, page sources,
fixes, the wikitext API, the client, the model and `kotlinx.coroutines.flow` are already imported; anything
else comes from Maven with `@file:DependsOn("group:artifact:version")`, and from another repository with
`@file:Repository("url")`.

### What `kwikibot run` needs

`kwikibot run` needs a JDK and the [`kotlin`](https://kotlinlang.org/docs/command-line.html) tool, no older
than the Kotlin kwikibot is built with. It takes `KOTLIN_HOME`'s `kotlin`, then the one on `PATH`, or the one
`--kotlin` names. The tool fetches `com.fenakhay.kwikibot:kwikibot-scripting` of the same version as
`kwikibot`, which compiles the script; `--scripting-version` and `--repository` fetch another. IntelliJ IDEA
completes a `.bot.kts` file once `kwikibot-scripting` is on a project's classpath.

A script is compiled once and kept as a jar in `~/.cache/kwikibot/scripts` (`XDG_CACHE_HOME`, or
`LOCALAPPDATA` on Windows), so running it again starts at once; it is compiled afresh when its text, its
dependencies, kwikibot or Kotlin change. `KWIKIBOT_SCRIPT_CACHE` names another directory, or `none` to turn
the cache off. A cache other users can write to is not used.

### Bundled scripts

The common jobs come ready to run by name, and `kwikibot scripts` lists them. Each reads its pages from
[page sources](#flags-and-page-sources) such as `cat:Name`, `transcludes:Template:Name` or
`special:DoubleRedirects`, and saves only with `--save`, like any bot:

```bash
kwikibot run category --move "Old name" --to "New name" --contact https://en.wiktionary.org/wiki/User:MyBot --save
```

| Script | What it does |
| --- | --- |
| `replace --from TEXT --to TEXT [--regex]`, `--fix NAME` | Replaces text in prose, leaving comments, templates and links alone; `--fix` makes a [fix set](configuration.md#fix-sets) |
| `category --add NAME`, `--remove NAME`, `--move FROM --to TO` | Adds, removes or moves a category |
| `template --rename NAME --to NAME`, `--remove NAME` | Renames or removes a template's calls |
| `redirects` | Fixes double redirects, and broken ones with `--broken`: retargeted after a move, else tagged with `--tag-broken` or deleted with `--delete` |
| `addtext --text TEXT [--top] [--unless REGEX]` | Adds text to the end or the start of pages |
| `wiktionary-layout [--rules …]` | Lays Wiktionary entries out as WT:ELE says |
| `touch` | Purges pages and updates their links |
| `unlink --target TITLE` | Removes the links to a page, leaving the words they showed |
| `cosmetic` | Makes the safe cosmetic changes, as minor edits |
| `listpages` | Lists the pages a source names, without logging in |
| `noreferences [--heading TEXT] [--templates NAME,…]` | Adds `<references />` to pages that cite with `<ref>` but list the citations nowhere |
| `movepages --from TITLE --to TITLE`, `--pairs FILE`, `--pattern REGEX --replacement TEXT` | Moves pages, leaving a redirect and moving the talk page unless `--no-redirect` or `--no-talk` |
| `delete --reason TEXT [--talk]` | Deletes pages |
| `undelete [--reason TEXT] [--talk]` | Restores deleted pages with all their revisions |
| `protect --edit LEVEL [--move LEVEL] [--expiry TIME]`, `--unprotect` | Protects pages, or lifts their protection |
| `upload [--prefix TEXT] [--description TEXT] FILE…` | Uploads files from this machine, or every file in a directory |
| `templatecount [--namespace N] [--list] TEMPLATE…` | Counts the pages that transclude each template, by namespace, without logging in |
| `pagestats [--top N]` | Counts the pages a source names, their size and the largest, without logging in |

Where no source is named, the scripts that can take their pages from what they change do so: the category
moved out of, the template renamed, the page unlinked. `kwikibot init-script --from replace` writes one out
to change. A script's own arguments are read with `ScriptArguments`, and `sweep(pages) { transform { … } }`
runs the rest as `botRun` does, with the common flags applied, `--diff-log` and `--skip-log` among them.

`movepages`, `delete`, `undelete`, `protect` and `upload` change pages without editing them, and list what
they would do until `--save` is given:

```bash
kwikibot run delete --reason "Housekeeping" "cat:Candidates for speedy deletion" --limit 20
kwikibot run movepages --pairs moves.txt --save --stop-page User:MyBot/Stop
kwikibot run movepages --pattern '^(.*) \(band\)$' --replacement '$1 (musical group)' "cat:Rock bands"
kwikibot run protect --edit autoconfirmed --move sysop --expiry 30d page:Volcano --save
```

They run through `act(pages) { page -> PageAction("delete …") { … } }`, which a script of your own can call
too: it asks the stop page before anything is read and again before each action, asks about each one with
`--ask`, honours `--limit`, and leaves a page with `skip("why")`. The account needs the right each one
takes: `move`, `delete`, `undelete`, `protect` or `upload`.

The arguments a script is always run with can go in `kwikibot.toml` under
[`[scripts.<name>]`](configuration.md#script-defaults), so `kwikibot run replace cat:Typos` can mean
`kwikibot run replace --fix typos cat:Typos`.

### The shell

`kwikibot shell` runs Kotlin a line at a time against the wiki in `kwikibot.toml`, logged in as a bot is, or
anonymously with `--anonymous`. It needs the same JDK and `kotlin` tool as `kwikibot run`.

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

!!! note "Kotlin only"
    The shell evaluates Kotlin. The npm package does not include it.

`wiki`, `options` and `config` are in scope, with `page`, `text`, `parse`, `ref`, `list` and `diff`, and
`await { }` for anything that suspends; `:help` lists them and the commands, `:paste`, `:load`, `:imports`,
`:trace` and `:quit`. A line with an open bracket or string goes on to the next.

The shell is read-only: a request that would change the wiki is refused before it is sent. With `--save`,
each one is shown, with its title, summary and size, and sent only once you answer `y`. Values are shown with
their control characters escaped, so text from a wiki cannot drive the terminal. There is no line history
yet.

## Guards, and undoing a run

Guards are checks an edit must pass before it is saved. None is on unless asked for:

- in code, `guards = EditGuards.ALL`, or `EditGuards(shrink = 0.2, categories = true)`;
- on the command line, `--guard all`, or `--guard shrink=0.2,blanking,categories,balance`;
- in `kwikibot.toml`, `guards = "all"` under `[run]`, which a guard set by the flags or the code overrides.

`shrink` stops an edit that takes away more than a share of the page, 30% unless told, `blanking` one that
empties it, `categories` one that takes it out of a category, and `balance` one that leaves `{{`, `[[` or
`{|` unclosed. A page a guard stops fails with `GuardTripped`, so it is in the report and `--retry-failures`
comes back to it; a dry run checks too.

!!! note "Kotlin only"
    The `guards` option is available from Kotlin; the npm package's `botRun` has none. A TypeScript bot
    still gets the guards that `--guard` and `[run]` set, through the `common` and `config` it passes to the
    run.

A run given `--state` records each edit it saves, and `kwikibot undo-run` puts them back with the wiki's
undo, newest first:

```bash
kwikibot undo-run --state DIR
kwikibot undo-run --state DIR --save
```

It is a dry run without `--save`. A page somebody edited since is left alone unless `--merge` says to try,
and a page the run created is listed for deleting by hand. In Kotlin, `wiki.undoRun(state, save = true)`
does the same and returns an `UndoReport`. Either refuses a directory whose `state.json` says it belongs to
another wiki.

!!! note "Kotlin only"
    The npm package has no `undoRun`; it is available from Kotlin and through `kwikibot undo-run`.

An edit can bring guards of its own, which take the place of the run's for it alone: `Edit(text, summary,
guards = EditGuards.NONE)` for an edit meant to empty a page, in a run that guards against blanking. An edit
can also post a new section under a heading of its own, `Edit(text, summary, section = "new",
sectionTitle = "Issue 7")`, and go without the bot flag, `bot = false`, as a message to people's talk pages
should.

## Changes that are not edits

Deleting, moving, purging or protecting pages one by one takes the same care as editing them, and
`actionRun` gives it: the stop page asked before each action and right before it is sent, `limit` and
`maxActions`, a stop when the account is refused, `--state` to resume, `--ask`, and a dry run that lists what
it would do. The action is planned for each page, and done only by a run that saves:

```kotlin
wiki.actionRun(wiki.stopPage()) {
    source(PageSourceSpec.parse("cat:Empty categories"), wiki)
    act { page -> PlannedAction("delete ${wiki.namespaces.format(page.title)}") {
        wiki.pages.delete(page, "Empty category")
    } }
    options.applyTo(this, wiki)
}
```

Each page ends as an `ActionOutcome`, and the run as an `ActionReport`. A bot with a loop of its own stops
on the same errors by asking `error.stopReason()`, and `Wiki.pace("delete", 5.seconds)` keeps its deletions
apart. `PageService.purgeResults` says what a purge did to each page.

## Trying template and module changes

`kwikibot compare-render` renders a sample of pages with the wiki's templates and modules, and again with
changed ones, and says what changes: new Lua errors first, then categories, Lua time and a diff of the HTML.
Every changed module stands in at once, so modules that `require` each other are tried together. It needs the
TemplateSandbox extension, which Wikimedia wikis have.

```bash
kwikibot compare-render --prefix User:Me/sandbox --pages transcludes:Module:links --limit 200 --report render.md
kwikibot compare-render --module Module:links=links.lua --limit 50
kwikibot compare-render --module Module:links=links.lua --module Module:languages=languages.lua --save
```

Copies saved under `--prefix`, as `User:Me/sandbox/Module:links`, stand in for `Module:links`. One `--module`
file is tried without saving anything; several are first saved as copies under `--upload-to`, by default
`User:<you>/kwikibot-sandbox`, which needs `--save`. Both renders parse each page's current wikitext fresh, so
the parser cache cannot pass off stale output as a change. The exit status is 1 when any page gets a new
error. In Kotlin, `RenderComparison(wiki, sandbox)` and `renderReport` do the same.

!!! note "Kotlin only"
    The npm package has no `RenderComparison` or `renderReport`; it is available from Kotlin and through
    `kwikibot compare-render`.

## Long runs

A run can last hours, and the client and `botRun` are built for that.

### Retries and edit conflicts

Replication lag, `429`, `readonly` and database errors are retried with backoff, waiting as long as the
wiki's `Retry-After` asks when it asks for longer. Retries are logged at `INFO`, and `WikiConfig.listener`
(the `listener` option of `connectWith` in TypeScript) hears every retry, every pause the wiki asks for and
every re-login.

A run that saves reads its pages and its stop page past any response cache. Each save carries the revision it
was computed from and `nocreate`. If someone edited the page in the meantime, the wiki merges the two edits
or, when it cannot, refuses the save. It also refuses a save to a page deleted since it was read.

### Resuming a stopped run

A run given a `RunState` records each finished page, the revision it was decided on and each save as they
happen, so a run stopped halfway can carry on where it was. This one resumes a run, then works through the
pages that failed:

=== "Kotlin"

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
                this.progress = progress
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

=== "TypeScript"

    ```typescript
    import { createProgress, EMPTY_PAGE_SOURCE, RunState } from "kwikibot/bot";

    const progress = createProgress({ total: null });
    const state = new RunState("state");
    try {
      const run = { transform: fix, dryRun: false, state, stateVersion: "2", stopPolicy: wiki.stopPage() };
      const report = await wiki.botRun({
        ...run,
        source: pages,
        resume: true,
        onOutcome: (outcome) => progress.record(outcome),
        onFinished: (finished) => progress.finishWith(finished),
      });
      console.log(report.toString());
      await wiki.botRun({ ...run, source: EMPTY_PAGE_SOURCE, retryFailures: true });
    } finally {
      state.close();
    }
    ```

On the command line, `--state DIR`, `--resume`, `--retry-failures` and `--state-version` do the same.

- `resume = true` carries on from where the last run into the directory stopped. The record assumes the
  same transform, so after changing the bot, resume into a fresh directory.
- One directory belongs to one wiki: its `state.json` names the wiki the first run into it was on, and a run
  on another throws `IllegalArgumentException` naming both before it reads a page. A directory from an older
  release has no `state.json` and is taken over as it is.
- `RunState(dir, version)`, or `stateVersion` on the run, ties the record to a version of the bot. When the
  version changes, the old files move to `previous-<old version>-<n>` inside the directory, never deleted,
  and the run starts from nothing.
- Pages that failed or were refused go to `failures.tsv` with why, and drop off it once they finish.
  `retryFailures = true` works through only those, from `state.failedPages()`, so it needs no source and does
  not read the one the bot sets. In TypeScript, give it `EMPTY_PAGE_SOURCE`.
- `BotReport.resumed` counts the pages a resumed run left out as done; `toString()` and
  `Progress.finish(report)` (`finishWith` in TypeScript) show it.

### Reading in batches, logs and progress

A run that reads far more than it edits sets `readBatch`, which reads fifty pages in one request instead of
one each:

=== "Kotlin"

    ```kotlin
    wiki.botRun(wiki.stopPage()) {
        source(pages)
        transform { fix(it) }
        readBatch = 50
    }
    ```

=== "TypeScript"

    ```typescript
    await wiki.botRun({ source: pages, transform: fix, readBatch: 50 });
    ```

`RunLog` writes unified diffs and JSON Lines skip records, and `Progress` keeps the rate, the time left and
what the run would change (or has saved) on one line that fits the terminal:

```
[████████▍           ] 42.1%  3,120/7,410  42.5/s  1m41s left  would change 87  skipped 3,001  failed 2
```

A run whose flags go through `CommonOptions.applyTo` shows it on its own, unless `--no-progress` says not to.
It is drawn on standard error, and only while that is a terminal, so a run piped into a file writes nothing
there. The line follows the terminal's width as the window is resized, and what is logged meanwhile is written
above it rather than through it. A bot that sets `progress` on the run, or records outcomes in a `Progress`
of its own, keeps its own; the flags' one steps aside.

- The bar fills in eighths of a cell, beside the share done to a tenth of a percent. A slow run gives its
  rate per minute or per hour, so a bot saving an edit every ten seconds reads `6.0/min`, not `0.1/s`.
- The rate is over the last ten seconds. The time left is over the last minute, so a run whose edits are
  throttled and whose reads are not still settles on an estimate, and it stops where `maxEdits` stops the
  run.
- The total comes from `expectedPages` on the run, cut to `limit`. `sweep` sets it from a source that knows its
  size: a list of titles, a file of them, and `cat:`, `subcats:` and `catfiles:`, which ask the wiki how many
  members the category has. A source that cannot tell, as a search, shows how many pages it has done instead.
- In a script, `sweep` draws it with Mordant when standard output is a terminal, with the bar and the counts in
  colour; `terminalProgress()` gives the same display to a script that runs `botRun` itself. Any other
  display implements `ProgressDisplay` and is given to `Progress(total, display)`.

## Edit preview reports

A bot-approval request asks to see what the bot would do before it saves. `RunReport` turns a run into a
report people can read: the run's counts, a table of the pages edited or to be edited with their summaries, a
unified diff for each of them, and the pages left alone, refused and failed with why. It is written in
wikitext to save on the request's page, in Markdown for an issue, or as one HTML file to open in a browser.

The shortest way is the `--report` flag, which writes one for any bot whose run takes the common flags
(`options.applyTo(this, wiki)` in Kotlin, `common` in TypeScript):

```bash
oldtonew transcludes:Template:old --limit 50 --report trial.wiki
oldtonew transcludes:Template:old --limit 50 --report trial.log --report-format markdown
```

The report is written when the run finishes, beside the bot's own `onOutcome` and `onFinished`. The format is
taken from the extension, `.wiki` or `.txt`, `.md`, `.html` or `.htm`, or from `--report-format`.

In code, a report records each outcome and is written once the run has finished:

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { createRunReport, reportTo } from "kwikibot/bot";

    const report = createRunReport({ format: "wikitext", maxDiffs: 50, title: "Trial run of MyBot" });
    const log = options.runLog(wiki);
    await wiki.botRun({
      source: pages,
      transform: fix,
      stopPolicy: wiki.stopPage(),
      onOutcome: reportTo([(outcome) => log.record(outcome), (outcome) => report.record(outcome)]),
      onFinished: (finished) => report.finish(finished),
    });
    report.write("trial.wiki");
    ```

`reportTo` hands each outcome to several handlers, here the diff log and the report. In TypeScript the format
is `"wikitext"`, `"markdown"` or `"html"`.

- Pages are in the order of their titles, whatever order they finished in, so two runs over the same pages
  give the same report. The first `maxDiffs` titles with a change get a diff, and the rest are listed by title. A
  section edit is shown as the new text of its section, since that is all it carries.
- A saved page links to `[[Special:Diff/<revision>]]` in wikitext; Markdown and HTML show the revision number.
- Titles, summaries and reasons are plain text in every format. In wikitext, a title is a link through a
  leading colon, so a category is linked to and the report is not put in it, and is shown through `<nowiki>`; a title
  MediaWiki could not link to is only shown. Diffs are in `<syntaxhighlight lang="diff">`, which needs the
  SyntaxHighlight extension, and a closing tag inside one is broken by a zero-width space. Markdown fences are
  longer than any run of backticks in the diff. HTML is escaped throughout, has its styles inside it and a
  dark mode, and fetches and runs nothing.

A report is never posted. Saving it on the wiki is the bot's own edit, made like any other.

## Metrics

A `Metrics` registry counts what a bot does, for a dashboard to read. `snapshot()` is for code, and
`prometheusText()` is the Prometheus text format, for whatever HTTP server the bot already has; kwikibot
serves none.

=== "Kotlin"

    ```kotlin
    val metrics = Metrics()
    val config = WikiConfig(userAgent, listener = MetricsListener(metrics))

    wiki.botRun(wiki.stopPage()) {
        onOutcome = metrics.outcomes()
        onFinished = metrics.finished()
    }
    metrics.observe(fleet, scope)
    ```

=== "TypeScript"

    ```typescript
    import { connectWith } from "kwikibot";
    import { createMetrics } from "kwikibot/fleet";

    const metrics = createMetrics();
    const wiki = await connectWith("en.wiktionary.org", contact, { login, listener: metrics.listener });

    await wiki.botRun({
      source: pages,
      transform: fix,
      stopPolicy: wiki.stopPage(),
      onOutcome: metrics.outcomes(),
      onFinished: metrics.finished(),
    });
    metrics.observe(fleet);
    const text = metrics.prometheusText();
    ```

The client's listener counts requests, `outcomes()` and `finished()` count a run's pages, and `observe`
counts a [fleet](many-bots.md)'s runs. In TypeScript, `joinListeners([metrics.listener, mine])` gives the
metrics listener beside one of your own.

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

`MetricsListener` is `metrics.listener` in TypeScript. Every label comes from a small fixed set, never a
title or a user, so the number of series stays fixed. In Kotlin, `count`, `gauge`, `adjust` and `observe`
record a bot's own metrics into the same registry.

!!! note "Kotlin only"
    The npm package's `Metrics` has no `count`, `gauge` or `adjust`, and its `observe` takes only a fleet;
    recording a bot's own metrics is available from Kotlin.
