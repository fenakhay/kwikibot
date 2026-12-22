# Changelog

Notable changes to kwikibot, newest first.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html). The public API of every
published module is recorded in `*/api/*.api` and checked on every build, so a breaking change
cannot reach a release without showing up as a diff first.

## [1.6.0] — 2026-12-22

Bots can be scripts run without a Gradle project, `kwikibot shell` works a wiki a line at a time, and any
bot can ask before each edit.

### Added

- Documentation at [docs.fenakhay.com/kwikibot](https://docs.fenakhay.com/kwikibot/): guides and every
  module's API reference, for the latest release and for `main`.
- `kwikibot run bot.bot.kts` and `kwikibot init-script`, to run a bot script without a Gradle project.
- `kwikibot-scripting`, the `.bot.kts` definition, with `bot { }`, `@file:DependsOn` and
  `@file:Repository`. JVM only, not in the umbrella.
- Bundled scripts that `kwikibot run` finds by name and `kwikibot scripts` lists, such as `replace`,
  `category`, `movepages`, `delete`, `protect`, `upload` and `wiktionary-layout`.
  `init-script --from <name>` copies one.
- `ScriptArguments`, for a script's own options and page sources, `sweep`, a `botRun` with the common
  flags, and `act`, for scripts that move, delete, protect or upload rather than edit.
- `[fixes.<name>]` and `[scripts.<name>]` in `kwikibot.toml`: fix sets for `replace --fix`, and default
  arguments for each script. `BotConfig.fix` and `scriptArguments`.
- Compiled scripts are cached in `~/.cache/kwikibot/scripts`, or in `KWIKIBOT_SCRIPT_CACHE`.
- `kwikibot shell`, Kotlin a line at a time against the wiki: read-only unless `--save`, which asks
  before each change.
- `TransportListener.onSend`, which can refuse a request, and a `botMain` hook for the client's settings.
- Edit guards, off by default (`--guard all`, `guards = EditGuards.ALL`): `shrink`, `blanking`,
  `categories` and `balance` fail the page with `GuardTripped` before it is saved.
- `kwikibot undo-run` and `Wiki.undoRun`, which revert the saves a run recorded in its `--state`
  directory, and refuse it on another wiki than the one it belongs to.
- `kwikibot compare-render`, `RenderComparison` and `renderReport`, which compare pages rendered with
  sandboxed templates and modules against the live ones, and `EditBuilder.contentModel`.
- `kwikibot-wiktionary`, not in the umbrella: `Entry` reads and edits English Wiktionary entries as
  WT:ELE lays them out, with `EntryNormalizer`, `InlineModifiers`, `TermPage`, `cln`, `topic` and
  `categorize`. `kwikibot wikt lang`, `entry` and `page`.
- `--ask`, which shows each edit's diff and asks before saving it, `e` changing it in `$EDITOR` first,
  and `BotRunBuilder.review`, `AskEachEdit`, `EditDecision` and `TextEditor`. On npm:
  `createCommonOptions({ ask: true })`.
- `DumpRevisions` (`LATEST`, `FIRST`, `ALL`) on `XmlDump.pages`, `scan` and `flow`. On npm: `revisions`.
- `DumpPage.model`, `format`, `isMinor`, `parentId`, `sha1`, `contributorId`, `isTextDeleted`,
  `isCommentDeleted` and `isContributorDeleted`. On npm too.
- `XmlDump.siteInfo`. On npm: `dumpSiteInfo` and `dumpSiteInfoOf`.
- Multistream lookup by title or page id: `XmlDump.pages(dump, index, titles, pageIds)` and
  `XmlDump.flow`. On npm: `dumpPagesByTitle` and `dumpPagesById`.
- `dump:` page sources, `dump:enwiktionary.xml.bz2@0`, and `PageSource.dump` and `ContentPageSource`: a
  dry run over a dump takes the text from the dump, not the wiki, and a saving run reads live only the
  pages the dump says it would change. `BotRunBuilder.sourceWithText`, and `recheckEveryPage` to read
  every one.
- Dumps of any size in a browser: `XmlDump.flow` on a `Blob`, decoded on Web Workers given
  `createWorker`. On npm: `dumpPagesOfBlob`, `dumpSiteInfoOfBlob`, `dumpPagesOfBlobByTitle` and
  `kwikibot/worker.mjs`.
- Progress shown by default in `botMain`, `sweep` and scripts, hidden with `--no-progress`, with its
  total from `expectedPages`, a `CountedPageSource`, or any other source listed ahead of the run:
  `421/900+`.
- `ProgressDisplay`, `ProgressSnapshot`, `Progress(total, display)`, and `terminalProgress()`, a coloured
  display for scripts. On npm: `maxEdits` on `createProgress`.
- `Parameter.positional` and `Parameter.named`, to build a template's parameters.
- `isIpAddress` and `isIpRange`, and `Wiki.urlOf`, a page's address.
- `BeforeWrite` and `WriteWithheld` in `kwikibot-net`, to hold back a write at the moment it would be
  sent, for a reason a check gives from the request and its wiki. Checks in one context add up.
- `removeLabels`, `removeDescriptions`, `removeSiteLinks`, `removeStatements`, `removeLemmas`, `addAliases`
  and `removeAliases` on `EntityEdit`, to take out or add one part of an entity in the same edit, without
  `clear`.
- `EditGroup`, which ends Wikidata edit summaries with the link EditGroups tracks a run's edits by.
- `SiteLinkConflict` and `LabelConflict`, both `EntityConflict`, for a Wikibase write that would clash with
  another entity, which `other` names. On npm: `conflictsWith`.
- `--stop-on-message`, `StopPolicy.newMessages` and `Wiki.stopOnMessages`, which stop a run when the bot's
  talk page has a new message, and `UserService.hasNewMessages`. `FakeUserService` in `kwikibot-testkit`.
  On npm: `stopOnMessage`.
- `--skip-edited-within` and `--skip-last-editor`, and `BotRunBuilder.skipEditedWithin` and
  `skipLastEditedBy`, which leave a page alone for its last edit, and `PageContent.user`. On npm:
  `skipEditedWithin`, `skipLastEditors` and `Page.user`.
- `WikimediaDumps`, which finds Wikimedia's content exports (`DumpSet.Export`) and its legacy articles and
  multistream dumps (`DumpSet.Legacy`), and `DumpCache`, which downloads a release with resume and checksum
  checks, at most three files at a time, and lists, verifies and prunes what it keeps. `CachedDump` reads a
  release in page order, and `DumpCache.open` one in a mirror's directory. On Toolforge, `/public/dumps` is
  read in place.
- `kwikibot dump get`, `dates`, `list`, `verify`, `prune` and `rm`, and `toolforge init --mount`.
- `wikidump:` page sources, `wikidump:@0` or `wikidump:enwiktionary/articles@0`, and
  `PageSource.dump(CachedDump)`, which read a release from the cache and download nothing. `dump:` takes a
  release's directory too.
  `ContentPageSource.version` names the release, so a run's `--state` starts afresh on the next one.
- On npm, Node only: `fetchDump`, `dumpDates`, `latestDump`, `findDump`, `cachedDumps`, `pruneDumps` and
  `CachedDump`.
- `Throttle.limit`, which keeps one action on one wiki, such as page moves, at least so far apart, and
  `Throttle.acquire(kind, endpoint, action)`, which keeps to it.
- `redirects --broken` fixes broken redirects: one whose target was moved is pointed where it went, and the
  rest are tagged with `--tag-broken` or deleted with `--delete`, unless they hold more than a redirect or
  point at a user page. `--tag-avoided` names the redirect a fix went past, as `{{R avoided double
  redirect}}` does. `RedirectFixer` and `RedirectFix`, which decide it.
- `actionRun`, which works through pages doing what is not an edit, such as deleting, moving or purging,
  with `botRun`'s stop checks, `limit`, `maxActions`, `--state`, `--ask` and progress: `ActionRunBuilder`,
  `PlannedAction`, `ActionOutcome`, `ActionReport`, `ActionDecision`, `AskEachAction`,
  `CommonOptions.applyTo(ActionRunBuilder, Wiki)` and `RunContext.actionOutcomes`. Scripts' `act` is built
  on it.
- `WikiError.stopReason()`, which says whether an error ends a run, and `StopReason.label` and
  `description`.
- `Edit.sectionTitle`, `bot` and `guards`: a new section under a heading of its own, an edit left without
  the bot flag, and guards for one edit in place of the run's. On npm: `sectionTitle`, `bot` and `guards`
  on `PageEdit`.
- `CommonOptionsDraft`, `CommonOption` and `OptionProblem`, which say what is wrong with a set of common
  options without throwing and in words that name no flag.
- `PageService.purgeResults` and `PurgeStatus`, which say what a purge did to each page. On npm:
  `purgeResults`.
- `Wiki.pace`, which keeps one action's requests to a wiki so far apart. On npm too.
- `SharedStop.state` and `StopState`: what the shared stop page last said, when, and why a read failed.
- `Question.runId`, which tells whoever answers which run asks, and `Fleet.start(…, runId)`, which starts
  a run under an id its host chose. On npm: `onAsk` is given the run's id, and `onQuestion` the question's
  `runId`.
- `special:Wantedcategories@5000`, a special page source capped at so many pages.
- `fleetMain(args, bots, credentials)` and `botMain(args, credentials)`, which log in with credentials a host
  gives in code rather than those in `kwikibot.toml` or the environment, saving and reading the stop page too.
- `Accounts(config) { account, endpoint -> … }`, a login for each account on each wiki, `null` refusing the
  account there, so a login goes only to the wikis it was given for. On npm: `createAccounts`'s `credentials`
  is given the wiki's `Endpoint`, and its `allowed` refuses an account on a wiki.
- `Accounts.forget`, which drops an account's sessions so that its next run logs in with changed credentials.
  On npm too.
- `EntryNormalizer.NUMBERED_HEADINGS`, `headingOrder` and `headingNames`, and `LanguageSection.withSection`'s
  `numbered`, for entries that number headings other than Etymology. `InlineModifier.nested`, a value read as
  a term with modifiers of its own, as `<audio:FILE<a:LABEL>>`.
- In `kwikibot-testkit`: `FakeListService`, listings seeded from maps; `FakePageService.purges` and
  `FakePurge`; and `MockTransport.wiki()`, a wiki whose real services answer through a mock transport,
  on `Wiki(transport, info, identity)`.

### Changed

- `XmlDump.pages`, `scan` and `flow` on `kotlinx.io`, and `dumpPages`, `dumpPagesOf` and `scanDump` on
  npm, read a page's latest revision, where 1.5.0 read the first; pass `DumpRevisions.FIRST` for that.
- `DumpPage` equality, hash and `toString` include the new fields, which the deprecated `java.nio` reader
  leaves unset.
- `PageContent` equality, hash and `toString` include `user`.
- `WikiError.Api` is open, so an extension's errors can say more while keeping their code.
- `XmlDump.scan` and `flow` on one worker are as fast as `pages`.
- `saves.jsonl` records each page's namespace and title.
- In a browser, `availableDumpWorkers` gives the number of cores.
- The progress line shows the share done to a tenth of a percent, a slow rate per minute or hour, and a
  steadier time left that follows the pace of throttled edits and stops at `maxEdits`; logs print above
  it.
- Requests slow down, up to eight times, after a `429`, a rate limit or replication lag, and speed up
  again as answers go through.
- A limit the wiki sets on the account, such as on edits, moves or uploads a minute, is asked for once
  the wiki first refuses a request for it, and from then on that action alone is spaced to stay under it.
- `redirects` points a double redirect at the end of its chain, never at a missing page or at a section
  the page lacks, and leaves a redirect alone rather than undo its last edit.
- `StopPolicy.allOf` reads a stop page named twice once, as when a bot and `--stop-page` name the same
  page.
- In a run told to save, `RunContext.open` opens a wiki where the account is outside the bot group for
  reading, where 1.5.0 failed the run; a write there throws `WriteWithheld`.
- `botMain` turns off kotlin-logging's startup line, unless `KOTLIN_LOGGING_STARTUP_MESSAGE` is set.
- Pages with many extension tags parse faster.
- Reading a dump allocates much less: decoded blocks reuse their buffers and pages are handed on as they
  are cut.
- Plain and gzip dumps read 3.5 to 10 times as fast natively, and on several workers 7 times as fast on
  npm and 1.6 times on the JVM.
- Gzip dumps decode faster on npm.
- `distinctPages`, `intersect`, `excluding` and `PageSource.repeating` tell pages apart by wiki and title, so
  a page listed with its id and one named by its title are one page.
- A cassette records an anonymous session's address as `192.0.2.1`, in every answer, and tells the client
  the same.
- Platform artifacts such as `kwikibot-wikitext-jvm` no longer repeat the API reference in their javadoc
  jar, which points at the multiplatform artifact's and at the documentation site.
- Built on Kotlin 2.5.0, where 1.5.0 was built on 2.5.0-RC2, and on kotlinx.serialization 1.13.0,
  kotlinx-datetime 0.9.0 and kotlinx-io 0.9.3.

### Fixed

- The progress line erases what a shorter redraw leaves behind, fits the terminal's real width, never
  cuts a figure short, and is not drawn into a file or a pipe.
- On JavaScript, `Wiki.signatures()` reads times in the wiki's own zone, not UTC.
- A run checks its stop page again right before each edit is sent, so an edit waiting on the throttle or
  a retry no longer goes out after the bot was stopped.
- `EventStreams` keeps a quiet stream through network resets instead of giving up.
- `FakePageService` gives a redirect's `redirectTarget`, as a wiki does.
- `LanguageSection.withSection` puts a pronunciation shared by numbered etymologies above `Etymology 1`.
- `Identity.isBot` is true for an account holding the `bot` right outside the local bot group, as a global
  bot flag gives it, so `botMain` and `Fleet` let it save.
- Several texts expanded in one request are joined the same way every time, so a cassette replays them.
- PetScan is reached at `petscan.toolforge.org`, which a POST no longer has to be redirected to.
- An XML dump with an attribute value not in quotes, such as `<redirect title=Lava>`, is refused with
  `DumpFormatException` instead of read with its first letter cut off.
- `BotReport.toString()` of a run stopped for no given reason says `stopped early`, not
  `stopped early: null`.
- A PetScan source, `EventStreams` or `FileService.download` given a 3xx it does not follow raises
  `WikiError.Transport.Refused` instead of an `IllegalStateException`.
- Table edits and `TableBuilder` refuse cells and attributes that leave a comment open, or a `{{`, `}}`,
  `[[`, `]]` or extension tag unpaired, which took in the rest of the table once saved.
- A cell's content that opens a table after a form feed, as `:\f{|`, is refused when it leaves it open
  and accepted when it closes it.
- Table edits are refused when the page they write would read the table differently parsed again: a `|`
  inside a tag or heading in new text, a `</nowiki>`, even in a comment, closing one already in the page,
  or a `[[` taken out that kept a template around the table from closing. A new row needs a cell.
- `&#x٣;` and other numeric references written with digits outside ASCII are text, as MediaWiki reads
  them.
- A line holding only a `<link>` MediaWiki keeps stays out of paragraphs, as a style sheet does, and a
  style sheet with text beside it no longer does.
- `ParseOptions` finds extension tags whose name begins outside ASCII, and takes an empty name.
- A closing tag ended by a null character, `</center\0>`, is written back as it was.
- An unclosed `<!--` on a heading's line is parsed as a comment, as MediaWiki reads it, not as text in the
  heading: `==<!--=` is a level-one heading followed by the comment.

## [1.5.0] — 2026-11-28

Many bots can run in one process with `kwikibot-fleet`, XML dumps read on every platform and core, and
the npm package covers the whole library. Replaced APIs are deprecated and work until 2.0.0, except npm's
flat imports.

### Added

- `kwikibot-fleet`: `Bot`, `Fleet` and `fleetMain` (`list`, `run`, `serve`), sessions shared per account,
  `SharedStop`, `Schedule.every` and `cron`, and `RecordingContext`. Not in the umbrella. On npm:
  `createFleet`, `fleetMain`, `every`, `cron` and `RunContext`.
- The npm package covers the whole library: every service, `wiki.botRun`, page sources, fixes, wikitext,
  EventStreams, SPARQL, `OAuth2`, `wiki.call`, and `createFakeWiki`, `FakePageService` and
  `MockTransport`, typed with literal unions.
- `XmlDump` on macOS, Linux, Windows and JavaScript, on `kotlinx.io`, decoding bzip2 on every core, with
  `XmlDump.flow` and `DumpFormatException`. On npm: `dumpPages`, `dumpPagesOf` and `scanDump`.
- `kwikibot toolforge init`, which writes a checked `jobs.yaml` for a bot's jar and prints its `toolforge
  envvars` lines.
- `kwikibot completion bash|zsh|fish`, and a manual page in the Linux packages.
- Releases carry an Arch Linux package, an SPDX SBOM and an attestation for every file.
- `RunReport` and `--report FILE`: a run as a wikitext, Markdown or HTML report for a bot-approval trial.
  On npm: `createRunReport`.
- `RunState` is bound to its wiki and `stateVersion` and records failures for `retryFailures`, and
  `BotReport.resumed` counts pages a resume skipped.
- `Cassette` in `kwikibot-testkit`, which records a session and replays it offline, secrets left out.
- Wikibase: `checkConstraints`, `checkStatementConstraints`, and lexeme lemmas, forms and senses.
- `Metrics`, with Prometheus text and request, retry, cache, run and fleet counters, and
  `BotRunBuilder.onFinished`.
- `LiftWing` revision scores and `Pageviews`.
- `FileService.uploadFromUrl`, `MetaService.serverTime`, `UserService.preferences`, `setPreferences`,
  `resetPreferences` and `email`, and `ExtensionService.globalUser` and `abuseLog`, whose default bodies
  keep services of your own compiling.
- Wikitext tables: `Markup.tables()`, spans laid out in a `grid`, edits that rewrite only their part, and
  `TableBuilder`.
- OAuth 1.0a: `Credentials.OAuth1`, from the environment or `[oauth1]` in `kwikibot.toml`.
- `Wiki.botRun(stopPolicy)`, `botRun(pages, stopPolicy, exclusionPolicy)`, `BotRunBuilder.maxEdits` and
  `conflictRetries`, and `StopPolicy.allOf`.
- `ApiDetector.discover`, `ResponseCache.scopedTo`, `transportFailure`, `statusFailure`, `EventStreams`
  retry settings, and `displayable` for terminals and logs.
- `BotPolicy(botName, task, rules)` and `Unlinker(capitalLinks, namespaces)`, for a wiki's own namespace
  names.
- `HostBoundCookies`, and `boundedText` and `excerpt`, which read a body only up to a limit.
- `EntityService.saveStatement` and `SavedStatement`, `Signatures.latest(wikitext, now)`, and an
  `AutoCloseable` `SparqlClient`.

### Changed

- kwikibot is licensed under the Mozilla Public License 2.0, where 1.4.0 was under MIT.
- The npm package is now `kwikibot`, not `@fenakhay/kwikibot`, and needs Node 22.3 or newer.
- On npm, all but the everyday names (`connect`, `Wiki`, `parse`, `botMain`, …) come from their area, as
  `import { cron } from "kwikibot/fleet"`, where 1.4.0 exported every name from `"kwikibot"`.
- `Credentials.OAuth1` is a new subtype, so an exhaustive `when` over `Credentials` needs a branch for
  it.
- `KWIKIBOT_CONFIG` is searched before the working and home directories.
- Writes, logins included, are no longer retried after a timeout, a dropped connection or a 5xx, and
  `Retry-After` waits ten minutes at most.
- A conflicted save reads the page again and reruns the transform, twice at most.
- A run that saves without a stop policy logs a warning, and `--stop-page` joins the run's stop policy
  instead of replacing it.
- A transform that throws `IllegalArgumentException` or `IllegalStateException` fails its page, not the
  run.
- `replaceSection` refuses a section that another one equals, and `mapTemplates` maps each template once,
  inner first.
- `withParameter` refuses a key holding `|`, `=`, a line break, a brace, a bracket or `<`, and a
  `Comment` refuses `-->`.
- An API error without a code reads as `unknown`, and a redirect the client did not follow is a refusal.
- Logged-in requests send `assertuser`, so a replaced session is caught and restored.
- Prose text fixes leave `<code>` alone, and `UserAgent` takes printable ASCII only.
- On JavaScript, the default client checks each redirect; a browser, which hides them, fails on one.
- Signatures dated over a day ahead no longer count as the latest, and downloads must match the size and
  SHA-1 the wiki reports, over HTTPS when the wiki is.
- Releases go to the Central Portal, then npm, then GitHub, from a tag on `main`.

### Deprecated

All removed in 2.0.0.

- `Wiki.botRun { }` and `botRun(pages) { }`: name the stop policy.
- `ApiDetector.detect`: use `discover`.
- `XmlDump` on `java.nio.file.Path` and `InputStream`: use `kotlinx.io`.

### Security

- A `kwikibot.toml` found in the working directory cannot send a login to a `server` it names; name it
  with `--config` or `KWIKIBOT_CONFIG`.
- `FileService.download` keeps a file inside its directory whatever its title says.
- `withParameter` refuses a comment or language conversion it does not close.
- Runs of `<` parse, and runs of spaces tidy, in linear time.
- A language code or server that could move a wiki to another host is refused, and so is a title fragment
  holding `|` or a control character.
- The cookie jar keeps a cookie only for the host or domain that set it.
- `DiskCache` files are their owner's alone and are never written through a link.
- An OAuth 2.0 token goes only to the wikis a client reaches.
- Strings from wikis and configuration are escaped before they reach a terminal or a log.
- Run state keys pages without their fragment and writes titles on one line.
- Tokens are never cached, and cache keys cannot collide through `&`, `=` or `|`.
- `ApiRequest` and `SparqlAuth.Cookie` print no secret, SPARQL cookies stay on their host, and its token
  goes over HTTPS only.
- A `continue` cannot change the action, assertion, format or token, and one that does not move ends the
  walk.
- Refused relogins count against the cap, upload file names are quoted, and detected and site-matrix
  hosts are checked.
- Answers, error pages, spools, event-stream lines and dump streams are bounded, and diffs and link scans
  run in linear time.
- The CLI replaces `kwikibot.toml` rather than writing through a link.

### Fixed

- The Linux `kwikibot` binary no longer aborts now and then with `corrupted double-linked list` on exit.
- `{{nobots}}` and `{{bots}}` count under every spelling, such as `{{Template:Nobots}}`.
- `Unlinker` unlinks only links into the target's namespace, and category edits ignore `[[:Category:X]]`.
- Text fixes leave file names in `<gallery>`, `<imagemap>` and `link=` alone.
- PetScan and PagePile errors are raised, not read as titles, passed-over titles are logged, and PagePile
  refuses another wiki's pile.
- The Linux packages name their dependencies, and the HTTP client finds certificates on Fedora, RHEL and
  openSUSE, or in `SSL_CERT_FILE`.
- `EntityService.setStatement` adds a new statement, and refuses an id that belongs to another entity.
- `DiskCache` keeps wikis and accounts apart and sweeps only its own files; the cache starts empty after
  the upgrade.
- The response cache is kept apart by the logged-in account and its rights.
- `EventStreams` resumes from the last event, with `Last-Event-ID`, when the server closes or goes quiet.
- Uploads are paced and retried by chunk.
- `FileService.download` raises on a refused download instead of saving the error page.
- `MetaService.message` caches per language and is thread-safe, and `$1` no longer takes the start of
  `$10`.
- `PageContent.redirectTarget` reads a redirect to another project as interwiki.
- `EditOutcome` fills in `currentRevision`, `level` and `captchaId`.
- `ProofreadText` gives any page back as it was.
- A cancelled stop check no longer stops the run, and a saving run checks right before each edit.
- `DumpPage.revisionId` no longer holds the contributor's id.
- `TerminalPrompt` reads off the caller's thread.
- `Wiki.signatures()` reads abbreviated month names and May, and warns when it falls back to UTC.
- A title with a `#fragment` is found in batch answers.
- The endpoint detector resolves links against the page it was redirected to, SPARQL retries failed
  connections, and `logout` warns when the wiki refuses it.
- `Markup.remove` says it removes every equal node.
- On npm: thrown non-`Error` values reject with `ThrownValue`, walks close cleanly, credentials print as
  their kind, listeners and logs see no secret, split UTF-8 characters survive, and promise results and
  types match their docs.
- The compounds example refuses `--save` without credentials.

## [1.4.0] — 2026-10-30

Every library module builds for macOS, Linux, Windows and JavaScript as well as the JVM, and the parser,
the client and bot runs are on npm. This release breaks source and binary compatibility with 1.3.0 despite
its minor version: Changed and Removed list every break.

### Added

- The `macosArm64`, `linuxX64`, `mingwX64` and `js` targets for every library module, beside `jvm`. XML
  dumps stay on the JVM, and a browser has no file APIs.
- `kwikibot` on npm, with TypeScript definitions, for Node 26 or newer and bundlers: the parser, `connect`,
  pages, lists as async iterables, Wikibase entities, `sparql` and bot runs.
- `environmentVariable(name)` in `kwikibot-net`, which reads `process.env` on JavaScript.
- `HttpMessageBuilder.identifyAs(userAgent)`, which sets `User-Agent`, and `Api-User-Agent` on JavaScript.
- `Spool` and `spool(prefix)` in `kwikibot-client`, which hold a streamed response to read a line at a
  time.
- `KWIKIBOT_MODULES` in the `kwikibot` umbrella, the artifact ids it brings in.
- JSON accessors in `com.fenakhay.kwikibot.protocol.decode`, from `string` to `objects`, which read an
  absent key, `null` and a value of the wrong type as absent.
- `--trial` and `CommonOptions.trial`: with `--save` and `--limit`, a bot saves as an account outside the
  bot group, for a wiki's trial edits.
- `HttpClient.withRequestPermit` in `kwikibot-net`, which holds a request until the client has room for it.
- `SignatureFormat(language, pattern, months, zone: String)`, which takes a zone by name, such as
  `Europe/Berlin`. The npm package needs no `@js-joda/timezone`.

### Changed

- Maven projects depend on the `-jvm` artifacts, such as `com.fenakhay.kwikibot:kwikibot-jvm`. Gradle
  resolves the same coordinates as before.
- A JVM project needs Kotlin 2.4 or newer to compile against kwikibot.
- Paths are `kotlinx.io.files.Path`, not `java.nio.file.Path`, in `DiskCache`, `FileService`, `BotConfig`,
  `CommonOptions` and `RunState`. `XmlDump` keeps `java.nio.file.Path` and `InputStream`.
- `RunLog` and `Progress` write to a `kotlinx.io.Sink`, not an `Appendable`, and are passed as
  `runLog::record` and `progress::record`.
- `RunState.finishedCount`, `isFinished`, `pin` and `record` suspend, and `finishedCount()` is a function.
- `botMain` returns `Unit`, not `Nothing`, and Java calls it as `BotMain.botMain`, not `BotMainKt.botMain`.
- `TerminalPrompt`'s `input` suspends.
- The `kwikibot` tool is a Kotlin/Native binary, not a GraalVM native image, and logs to standard error
  everywhere.
- `mapNodes` and `replaceText` hand back unchanged nodes as the same instances, so a pass that changes
  nothing allocates next to nothing.
- JSON `null` reads as absent, where 1.3.0 read it as the text `"null"`.
- A value of the wrong type reads as absent, or is skipped, instead of throwing. A field kwikibot cannot do
  without still fails.
- `{"errors":{}}`, and any other error shape MediaWiki does not send, reads as no error.
- A flag sent as `""` or `1` reads as false, a malformed revision timestamp as absent, and an interwiki row
  without a prefix is skipped.
- A magic word is case-sensitive only when its `case-sensitive` flag is `true`.
- `EventStreams` reads a `wiki`, `title`, `user`, `comment` or `type` sent as a number or a boolean as
  text.
- `ExtensionService.lintErrors` gives no `range` for a location that is not two numbers.
- `Messages` has a plural rule for every language CLDR 49 covers, where 1.3.0 had seventeen and gave the
  others English's.
- `replaceText`, `containsText` and `textIn` leave an argument's name alone unless the scope includes
  templates.
- `Markup.allNodes()`, `templates` and `wikilinks` run 2 to 2.6 times as fast on the JVM.
- A client has at most 3 requests in flight, as Wikimedia's rate limits ask, where 1.3.0 allowed 32 per
  host on the JVM and macOS. `--http-connections` sets it.
- `HttpSettings.maxRequestsPerHost` and its `[http]` key are now `maxConcurrentRequests`. The old key warns
  as unknown.
- `FakePageService.edits` is a `List`, not a `MutableList`, and gives the edits so far on each read.

### Removed

- The 22 hidden declarations kept so code compiled against 1.1 and 1.2 still links, such as the old
  constructors of `BotConfig`, `Edit` and `WikiConfig`.
- The `java-diff-utils`, `ktoml-file` and `ktoml-core` dependencies. `kotlin-logging-jvm` is now
  `kotlin-logging`.
- Decoding of formatversion=1 answers, such as text under `"*"`. kwikibot asks for formatversion=2.

### Fixed

- A chunked upload of a file cut short while it was sent stops at the short chunk, and the wiki refuses the
  incomplete file.
- An `EventStreams` event whose `meta` or `revision` is not an object no longer ends the stream.
- `lists.languageLinksOn` skips a link without a language code instead of failing.
- `SiteInfo.decode` throws `WikiError.Api` with the code `nositeinfo` on an answer that names no wiki.
- A suppressed move decodes to `LogDetails.None`, and a move to a target that is not a title keeps its
  fields.
- Wikibase entities decode with labels, descriptions, aliases, claims, statements or sitelinks sent as
  `[]`.
- A Wikibase data value in the wrong shape is `DataValue.Unknown` instead of throwing.
- The disk cache no longer throws on an entry in the wrong shape, and deletes an entry without a response.
- `{"errors":["maxlag"]}` and `{"error":"maxlag"}` throw a `WikiError`, not `IllegalArgumentException`.
- `whoAmI` and token requests throw `WikiError.Api` on a `userinfo` or `tokens` block in the wrong shape.
- A PagePile list no longer fails as a whole when one entry is not a title.
- `Messages` gives Polish 21, 31 and 101 the many form, and `arz`, `ary`, `be-tarask`, `sr-ec` and `sr-el`
  the rule of the language they fall back to.
- An empty answer to `ScriptedPrompt` takes the default, or the first choice, as Enter does at a terminal.
- `Markup.text` keeps a bare URL, so `Template.value` of `url=https://…` is no longer empty.
- `Template.withParameter("3", value)` on a call with one positional parameter sets the third, not the
  second.
- `removeCategory` takes a category's line break with it on the first or last line too.
- `containsText` and `textIn` no longer read an external link's URL, which `replaceText` never changes.
- `CosmeticChanges.HTML_EMPHASIS` leaves an empty `<b></b>` or `<i></i>` alone.
- `CosmeticChanges.HTML_ENTITIES` no longer throws on `&#1114112;`, and keeps references such as `&#124;`
  and spaces as written.
- `FakePageService` keeps the text of a new section added with `prependText`.
- The `Credentials.OAuth2` and `WikiHttpClient` docs say the client keeps the wiki's cookies with a token,
  as it always has.
- `FakePageService` no longer loses edits when a bot run calls it from several threads.
- Templates, links or tags nested a few hundred deep no longer overflow the stack in `Wikitext.parse`,
  `serialize()` and the tree operations.

## [1.3.0] — 2026-10-18

`botMain` sets up a bot in one call, `renderer.parse` and `expandTexts` take a revision, and old revisions
are read many to a request. Source-compatible but for new cases of `WikiError.Transport`, `StopReason` and
`Title.Invalid.Reason` and two new parameters on `PageService.expandTexts`, and binary-compatible but for
`expandTexts` and the constructors and `copy` of `RenderRequest` and `ParsedPage`.

### Added

- `botMain(args) { … }` with `BotStart`, which reads the common flags and `kwikibot.toml`, logs in, and
  refuses an anonymous session and a save outside the bot group.
- `RevisionService.contentsAt`, which reads many old revisions in one request, and
  `PageDecoder.decodeContents`.
- `ParseProperty.LIMIT_REPORT` and `ParsedPage.limitReport`, and `RenderRequest.revision` and `parser`,
  with `Parser.LEGACY` and `PARSOID`.
- `sandbox` and `revision` on `PageService.expandTexts`.
- `Template.functionName` and `functionArgument`, a parser function's name and what follows its colon.
- `WikiError.Transport.Refused`, `StopReason.REFUSED` and `Title.Invalid.Reason.UNKNOWN_NAMESPACE`.

### Changed

- A 4xx whose body is not an API answer is raised at once as `WikiError.Transport.Refused`, where 1.2.0
  retried it five times, and stops a run with `StopReason.REFUSED`.
- A request that times out fails with `WikiError.Transport.Timeout`, not `Unreachable`.
- A run whose stop policy refuses, or cannot be checked, before anything is read returns a stopped
  `BotReport` instead of throwing.
- `Wiki.templateNames` gives names as a call writes them, without `Template:` unless the bare name means
  another namespace.
- A title in a namespace the wiki lacks is invalid to `Title.parse`, and `NamespaceMap.format` throws
  `WikiError.Page.BadTitle` on it.
- `Title.parse` rejects a title holding U+FFFD, as MediaWiki does, and so a reference to no valid
  character.

### Removed

- The macOS Intel build of the `kwikibot` tool. Homebrew on an Intel Mac refuses the formula.

### Fixed

- `CosmeticChanges.EMPTY_SECTIONS` keeps a heading whose subsections have content, such as `==English==`
  above `===Noun===`.
- `replaceText` with `TextScope(comments = true)` no longer closes an unclosed `<!--`.
- `ReformatIsbns(toIsbn13 = true)` keeps an ISBN's hyphens and leaves a thirteen-digit one as written.
- With `readBatch` above one, each page reaches `onOutcome` as soon as it is done, and the calls never
  overlap.
- `lists.specialPage()` and `revisions.deletedHistory` work, and `pages.categoryInfo` calls only hidden
  categories hidden.
- `ParsedPage.images` names files with spaces, not underscores.
- `revisions.contentAt` reads an old revision's redirect target from that revision.
- `Title.parse` no longer throws on a character reference past U+10FFFF.
- The `kwikibot` tool exits with a failure status when a command fails, prints no stack trace for a
  configuration mistake, and calls a blank password variable unset.

## [1.2.0] — 2026-10-02

Long runs survive a lost session and resume after a stop, and the parser reads wikitext as MediaWiki does.
Source-compatible but for `PageOutcome.NotAttempted`, and binary-compatible but for `copy` on the classes
that gained properties.

### Added

- A renamed API value is sent under the name the wiki takes, read from its `paraminfo`.
- `ParseProperty.TOC_DATA`, `ParamInfo.values`, `isDeprecated` and `prefetch`,
  `WikiError.Configuration.Unsupported` and `SiteInfo.hasVersion`.
- `WikiConfig.onWarning`, `ApiWarning.code` and `isDeprecation`, and `FailOnDeprecation` in the testkit.
- `ExtensionService.abuseFilters`, and `newPages` and `newPageStats` for PageTriage.
- Re-login: when the wiki ends a session, the client logs in again and repeats the request, at most
  `WikiConfig.relogins` times.
- `WikiConfig.listener`, a `TransportListener` that hears responses, retries, pauses and re-logins.
- `WikiConfig.http`, `Identity.batchLimit` and `withContent(..., concurrency)`.
- `PageService.freshContents`, `expandTexts` and `redirectsTo`, `RenderService.parse` with
  `TemplateSandbox`, and `Wiki.templateNames`, `requireGroup`, `parseOptions` and `titleRules`.
- `BotRunBuilder.createMissing`, `state` and `resume` with `RunState`, `Edit.tags`, `section` and
  `createOnly`, `BotReport.stopReason` and `StopPolicy.check()`.
- `CommonOptions.parse(args)`, `Credentials.fromEnvironment()`, `BotConfig.connect(client)`, and `[oauth]`,
  `[run]`, `[http]` and `[retry]` in `kwikibot.toml`.
- `XmlDump` reads `.bz2` and multistream dumps, `XmlDump.scan(path, workers)` reads one in parallel, and
  `DumpPage.redirectTarget`.
- `ParseOptions`, `Wikitext.parseExact` and `roundTrips`, raw keys and values on templates and parameters,
  `TitleRules`, `MagicWords`, `mapTemplates` and `Markup.ranges()`.
- `<pre format="wikitext">`, `<inputbox>` and `<DynamicPageList>` bodies are read as MediaWiki expands
  them, with `ParseOptions.preprocessedTags`.
- `MockTransport`, `FakeWiki` taking any service, `FakePageService` refusing edits as a wiki does, and
  `EditBuilder.validate()`.

### Changed

- A saving run reads pages and the stop page past the response cache, and saves to existing pages with
  `nocreate`.
- A stopped run takes no more pages, and those it held are `NotAttempted`, not `Skipped`.
- With `readBatch` above one, each page is reported as it finishes.
- `readonly` and database errors are retried with backoff, and retries are logged at `INFO`.
- A client allows 32 requests at once, not five, and a bot account queries 500 titles at a time, not 50.
- Parsed trees follow MediaWiki where 1.1 did not, for stray `[`, `|` and `=`, headings, unclosed `<!--`,
  which HTML tags count, and `{{PAGENAME|x}}`.
- `Template.title` keeps nested templates, and `Markup.headings()` gives section headings only.
- HTML tags pair where MediaWiki ends them: a `<span>` ends at a paragraph break or a heading, a `<div>`
  does not.
- Serializing a tree is about twice as fast.
- `RunLog` names pages with their namespace, and `Progress` shows the rate and time left.
- `kwikibot.toml` is looked for in the home directory too, and an unknown key warns.
- Opening a wiki older than MediaWiki 1.39 logs a warning.
- Built on Kotlin 2.4.20, Ktor 3.6.0 and SLF4J 2.0.20.

### Deprecated

- `ParseProperty.SECTIONS`: use `TOC_DATA` (MediaWiki 1.46, T319141).
- `AbuseFilterProperty.STATUS`, `PRIVATE`, `PROTECTED` and `SUPPRESSED`: use `FLAGS` (MediaWiki 1.47,
  T435834).
- The 1.1 constructors and `withContent` signatures, hidden so code compiled against 1.1 still links.

### Fixed

- `recentChanges` and `watchlistChanges` work without the `patrol` or `patrolmarks` right, and the
  watchlist reports patrolled changes.
- `allUsers` asks only for properties `list=allusers` takes.
- `ParamInfo.limit` is set.
- `lintErrors` checks that Linter is installed.
- `EntityService.search` no longer sends `type=mediainfo`, which the API refuses.
- `requireVersion` names the required and running versions the right way round.
- `backlinks(includeRedirects = true)` keeps pages that link through a redirect.
- `backlinksOf`, `transclusionsOf` and `fileUsageOf` follow every continuation.
- `PageContent.redirectTarget` is set.
- `Template.withParameter` no longer writes a value that changes the template's parameters.
- `shortenUrl` sends no token, and uploads assert the account.
- A closing tag keeps its spacing and case, a bare attribute its trailing space, and a bare URL ends with
  its heading or parameter.
- `Markup.replace`, `mapNodes` and `replaceText` reach tag attributes.
- `CosmeticChanges.HTML_EMPHASIS` no longer turns an unclosed or multi-line `<b>` into `'''` that ends
  sooner, and `EMPTY_SECTIONS` no longer joins a heading to the line before.
- `XmlDump` closes a file whose sequence is never read, and reads past the JDK's entity limit.
- `FakePageService` keeps `Template:X` and `X` apart.

## [1.1.1] — 2026-09-06

### Fixed

- `SparqlClient.selectStreamed` returns the rows, where 1.1.0 returned none.

## [1.1.0] — 2026-09-05

A bot holds far less in memory, so a sweep of German Wiktionary's 353,005 entries finishes.
Source-compatible except where Changed says, and not binary-compatible with 1.0.x.

### Added

- `SparqlClient.selectStreamed(query) { rows -> … }`, which hands rows over as they are read.
- `ExternalSources.withPetScanTitles(...)`, the streamed form of `petScanTitles`. PetScan and SPARQL
  sources no longer hold their whole list.
- `BotReport.problems` and `problemsTruncated`, the refusals and failures, at most
  `BotReport.PROBLEM_LIMIT`.

### Changed

- `BotReport` holds counts, not every outcome, and `outcomes` is gone. `BotRunBuilder.onOutcome` sees each
  outcome as it happens.
- PetScan is read as plain text, a ninth of the JSON's size. `ExternalSources.petScanTitles` suspends, and
  `titlesFromPetScan` is gone.
- A chunked upload reads a chunk at a time, so a 2 GB file no longer needs 2 GB of heap.
- Parsing allocates 23.26 bytes per source character, down from 24.72.

## [1.0.3] — 2026-09-03

### Added

- `SparqlClient` takes credentials, such as `SparqlAuth.wcqs(token)` for the Commons Query Service, and
  retries a `429` or `5xx` as `RetryPolicy` says.
- `SparqlClient.COMMONS` and `LINGUA_LIBRE`, beside `WIKIDATA`.
- `ExternalSources.sparql(...)`, a query service as a `PageSource`.
- `ExternalSources.petScan(parameters, ...)`, which takes the query itself rather than a saved PSID.
- `ExternalSources.petScanTitles(...)`, which gives titles rather than pages to edit.
- `BotRunBuilder.readBatch`, the pages read per request, 1 by default.
- `Section.withSubsectionAt(index, subsection)`, where `withSubsection` appends.

### Changed

- Every public type moved into a subpackage named for what it does, so every import changes: `model.Title`
  is `model.title.Title`, and `client.PageService` is `client.service.PageService`.
- Implementation classes left the public packages for `internal` ones.
- `ExternalSources.petScan` and `pagePile` take a `UserAgent`.
- `SparqlClient`'s constructor takes two more parameters, with defaults. Not binary-compatible with 1.0.x.

### Fixed

- `ExternalSources.petScan` and `pagePile` send a `User-Agent`, as Wikimedia's policy asks.
- `''italic''` and `'''bold'''` end with their line, as in MediaWiki, so an unmatched `'''` no longer hides
  the sections after it.

## [1.0.2] — 2026-09-02

### Changed

- `kwikibot` is a native binary, not a bundled JVM, and starts in 94 ms instead of 560 ms.

## [1.0.1] — 2026-09-02

### Changed

- `UserAgent.LIBRARY_VERSION` is a `val`, not a `const val`. Not binary-compatible with 1.0.0.
- Without a jar to read, the version is `dev`.

### Fixed

- A release reports its own version, not the one before it.
- A missing configuration prints a message, not an `IllegalArgumentException` and a stack trace.
- The Homebrew formula downloads the published archives, with their real checksums, and its `kwikibot`
  starts.

## [1.0.0] — 2026-09-02

First release.

### Added

- Pages read singly and in batches, edited with a full `EditOutcome`, moved, deleted, undeleted, protected,
  rolled back, undone, watched and purged, with section edits, `testActions` and `flagged()`.
- Lists, from category members and backlinks to logs and watchlists, as cold `Flow`s with filters for
  namespace, title, subpage depth and set operations.
- `Markup`, a lossless wikitext parser and editor: sections, templates, categories, language links, scoped
  text replacement, unified diffs, ISBNs, signature times and `CosmeticChanges`.
- Wikibase items, properties, lexemes and MediaInfo as a sealed `Entity`, with statements, qualifiers,
  references and data values.
- EventStreams with resumable offsets, SPARQL, XML dumps, PetScan and PagePile.
- `Family`, `SiteMatrix`, `ApiDetector`, `paramInfo`, and `requireRight`, `requireExtension` and
  `requireVersion`.
- Throttling, `maxlag` and rate-limit retries, a disk response cache, and continuation as a `Flow`.
- GeoData, PageImages, TextExtracts, WikibaseClient, Linter, Echo, Thanks, UrlShortener, FlaggedRevs,
  GlobalUsage and ProofreadPage, each refusing when absent.
- `botRun`, a dry run by default, with bounded concurrency, a fail-closed `StopPolicy`, `{{nobots}}`
  exclusion, page sources, filters, `RunLog` and `Progress`.
- `kwikibot-testkit`, with `FakeWiki` and `FakePageService`, so a bot's tests need no network.
- `kwikibot`, a command-line tool that tells whether a problem is the bot or the wiki, in Scoop, Homebrew,
  Debian and RPM packages and archives.

[1.7.0]: https://github.com/fenakhay/kwikibot/compare/v1.6.0...HEAD
[1.6.0]: https://github.com/fenakhay/kwikibot/compare/v1.5.0...v1.6.0
[1.5.0]: https://github.com/fenakhay/kwikibot/compare/v1.4.0...v1.5.0
[1.4.0]: https://github.com/fenakhay/kwikibot/releases/tag/v1.4.0
[1.3.0]: https://github.com/fenakhay/kwikibot/releases/tag/v1.3.0
[1.2.0]: https://github.com/fenakhay/kwikibot/releases/tag/v1.2.0
[1.1.1]: https://github.com/fenakhay/kwikibot/releases/tag/v1.1.1
[1.1.0]: https://github.com/fenakhay/kwikibot/releases/tag/v1.1.0
[1.0.3]: https://github.com/fenakhay/kwikibot/releases/tag/v1.0.3
[1.0.2]: https://github.com/fenakhay/kwikibot/releases/tag/v1.0.2
[1.0.1]: https://github.com/fenakhay/kwikibot/releases/tag/v1.0.1
[1.0.0]: https://github.com/fenakhay/kwikibot/releases/tag/v1.0.0
