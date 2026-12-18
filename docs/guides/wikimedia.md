# Running on Wikimedia wikis

A bot on a Wikimedia wiki runs under [the bot policy](https://meta.wikimedia.org/wiki/Bot_policy)
of that wiki, and under Wikimedia's
[User-Agent policy](https://foundation.wikimedia.org/wiki/Policy:Wikimedia_Foundation_User-Agent_Policy),
[API etiquette](https://www.mediawiki.org/wiki/API:Etiquette) and
[rate limits](https://www.mediawiki.org/wiki/Wikimedia_APIs/Rate_limits). kwikibot's defaults
follow those rules, so in code a bot only has to supply a user agent with a way to reach you:

=== "Kotlin"

    ```kotlin
    val config = WikiConfig(UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"))
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";

    const contact = "https://en.wiktionary.org/wiki/User:MyBot";
    const wiki = await connect("en.wiktionary.org", contact);
    ```

The contact is a URL or email address the wiki's operators can reach you at. Wikimedia blocks
requests without one. In `kwikibot.toml` it is `[bot] contact` (see
[Configuration](configuration.md)).

## Before saving anything

1. Give the bot its own account, and ask the wiki's community for approval as its policy says.
   Most allow a limited trial before approval.
2. Run it dry first, and read the diffs it would make. A trial comes before the bot flag, and
   `botMain` refuses `--save` for an account outside the bot group unless `--trial` says this is
   one: `--save --trial --limit 20`. A trial needs `--limit`, which counts pages taken from the
   source, not edits, so `--limit 20` works through twenty pages however many it changes.
3. Ask for the bot flag once approved. Flagged bots are exempt from Wikimedia's API rate limits,
   and their edits stay out of most people's recent changes. `kwikibot whoami` prints `bot: true`
   once the flag is there.
4. Give people a way to stop it: a stop page that says `false` until someone changes it, and an
   operator who answers on the bot's talk page.

A bot can check the flag itself, for example before a long run:

=== "Kotlin"

    ```kotlin
    if (!wiki.identity.isBot) println("${wiki.identity.name} has no bot flag yet")
    ```

=== "TypeScript"

    ```typescript
    if (!wiki.user.groups.includes("bot")) console.log(`${wiki.user.name} has no bot flag yet`);
    ```

## A saving run

A run computes its edits without sending them until it is told to save. A saving run on a Wikimedia
wiki also wants a stop page, which has to exist and say `false` for the bot to go on, so an
administrator stops the bot by editing it. `stopPage()` uses `User:<account>/Stop` unless given
another title:

=== "Kotlin"

    ```kotlin
    val report = wiki.botRun(wiki.stopPage()) {
        source(PageSourceSpec.parse("transcludes:Template:old").pages(wiki))
        transform { page -> Edit(page.text.replace("{{old}}", "{{new}}"), "replacing {{old}} with {{new}}") }
        dryRun = false
    }
    ```

=== "TypeScript"

    ```typescript
    import { parsePageSource } from "kwikibot/bot";

    const report = await wiki.botRun({
      source: parsePageSource("transcludes:Template:old"),
      transform: (page) => ({ text: page.text.replace("{{old}}", "{{new}}"), summary: "replacing {{old}} with {{new}}" }),
      dryRun: false,
      stopPolicy: wiki.stopPage(),
    });
    ```

A command-line bot gets the same from its flags: `--save` and `--stop-page User:MyBot/Stop`.
[Writing a bot](writing-a-bot.md) covers runs in full.

## What kwikibot does without being asked

| | Default | Kotlin | TypeScript | `kwikibot.toml` or flag |
|---|---|---|---|---|
| User agent | Required, with a contact | `WikiConfig.userAgent` | `userAgent`, or the library's name with the `contact` argument | `[bot]`, `--contact` |
| `maxlag` | 5 seconds | `WikiConfig.maxlag` | `maxlag` | `maxlag` |
| Pacing | At least 100 ms between reads and 10 s between writes | `WikiConfig.throttle` | `throttle` | `[throttle]`, `--read-delay`, `--write-delay` |
| Retries | 5, waiting 1, 2, 4, 8 and 16 s, or as long as `Retry-After` asks | `WikiConfig.retry` | `retry` | `[retry]` |
| Session loss | Logs back in, up to 3 times in ten minutes | `WikiConfig.relogins` | `relogins` | `[retry] relogins` |
| Saving | A dry run | `dryRun` | `dryRun` | `--save` |
| Requests in flight | 3 at a time, to every wiki of a client together | `HttpSettings.maxConcurrentRequests` | `http.maxConcurrentRequests` | `[http]`, `--http-connections` |
| Concurrency of a run | 4 pages read and 1 written at a time | `readConcurrency`, `writeConcurrency` | `readConcurrency`, `writeConcurrency` | `[run]` |
| `{{nobots}}` | Honoured as the logged-in account by `botRun` on a wiki | `exclusionPolicy` | `exclusionPolicy` | |
| Stop page | None, and a saving run without one logs a warning | `stopPolicy`, the argument of `wiki.botRun` | `stopPolicy` | `--stop-page` |
| Talk-page messages | Not checked | `StopPolicy.newMessages`, `wiki.stopOnMessages()` | `stopOnMessage` in the common options | `--stop-on-message` |
| Edit conflicts | Read again and transformed again, up to 2 times | `conflictRetries` | `conflictRetries` | |

`WikiConfig` settings belong to the client, and the TypeScript ones go in the options of
`connectWith` or `createClient`. The rest belong to a run: the Kotlin ones are set in the
`botRun { }` block, and the TypeScript ones in the object `botRun` takes. `exclusionPolicy = null`
(Kotlin) or `exclusionPolicy: null` (TypeScript) opts out of `{{nobots}}`; the npm package's
shorter `wiki.run` does not check it.

Every client setting written out at its default:

=== "Kotlin"

    ```kotlin
    val config = WikiConfig(
        userAgent = UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"),
        maxlag = 5,
        throttle = Throttle(read = 100.milliseconds, write = 10.seconds),
        retry = RetryPolicy(maxRetries = 5, initialDelay = 1.seconds),
        relogins = 3,
        http = HttpSettings(maxConcurrentRequests = 3),
    )
    ```

=== "TypeScript"

    ```typescript
    import { connectWith } from "kwikibot";
    import { UserAgent } from "kwikibot/client";

    const wiki = await connectWith("en.wiktionary.org", contact, {
      userAgent: new UserAgent("MyBot", "1.0", contact),
      maxlag: 5,
      throttle: { read: 100, write: 10_000 },
      retry: { maxRetries: 5, initialDelay: 1_000 },
      relogins: 3,
      http: { maxConcurrentRequests: 3 },
    });
    ```

    Times are in milliseconds.

`maxlag` set to `null` leaves the parameter out, which only makes sense for a self-hosted wiki.

## Rate limits

Wikimedia asks for no more than three requests at a time, and a client sends no more than that
however many pages a run works on: a request with no room waits for one in flight to be answered.
Raise `maxConcurrentRequests` only for a wiki whose operators allow more.

Wikimedia also holds an account without a bot flag to a number of requests a minute that the
default read pacing can exceed. A request over the limit is answered `429`, and kwikibot waits as
long as the answer asks.

Each wiki further limits how often an account edits, moves, uploads, purges or rolls back, to so
many times a minute, unless the account holds `noratelimit`, as bots usually do. The first time
the wiki refuses a request for that, kwikibot asks it for the account's limits once, and from then
on spaces that action on that wiki to stay under its limit, without slowing anything else. A
faster `write` pace than the limit allows is cut down to it rather than refused again and again.

A bot can hold one action to a pace of its own the same way, on top of the `write` pace:

```kotlin
config.throttle.limit(ApiEndpoint("en.wikipedia.org"), mapOf("move" to 30.seconds))
```

Every wiki opened on one `WikiClient` shares one throttle, so a pause Wikidata asks for holds back
Wiktionary too.
