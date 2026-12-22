# Many bots in one process

`kwikibot-fleet` is for a project with several bots. Each bot is an id, a description, an optional schedule
and account, and a `run` function, and a fleet runs them in lanes: at the same time as each other, one
at a time within a bot, with a failure staying in its run. The bots share logins, a request budget per
account and one stop page.

## A fleet program

This program holds two bots. `OldTemplateBot` takes `{{old}}` off the pages that use it, every day at 03:00
Berlin time:

=== "Kotlin"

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

=== "TypeScript"

    ```typescript
    import { parsePageSource } from "kwikibot/bot";
    import { type BotSpec, cron, fleetMain } from "kwikibot/fleet";

    const oldTemplateBot: BotSpec = {
      id: "oldtemplate",
      description: "Takes {{old}} off the pages that use it.",
      schedule: cron("0 3 * * *", "Europe/Berlin"),
      run: async (context) => {
        await context.wiki.botRun({
          source: parsePageSource("transcludes:Template:old"),
          transform: (page) => ({ text: page.text.replaceAll("{{old}}", ""), summary: "removing {{old}}" }),
          common: context.options,
          stopPolicy: context.stopPolicy,
          maxEdits: 500,
          onOutcome: context.outcomes,
        });
      },
    };

    fleetMain(process.argv.slice(2), [oldTemplateBot, newsletterBot]);
    ```

A bot's run gets everything from its `context`: the wiki as its account, the fleet's stop policy, the common
flags it was started with, and `outcomes`, which counts each page for the fleet. In TypeScript,
`context.run(titles, summary, transform, maxEdits)` is a shorter form for a list of titles, whose transform
takes a page's text and returns the new text or `null`.

## Running it

The program takes `list`, `run <bot>`, `run --all` and `serve`, along with the common flags and
`kwikibot.toml`:

```bash
mybots list
mybots run oldtemplate --limit 20
mybots run --all --save
mybots serve --save
```

`serve` keeps running the bots that have a schedule. `--all` means every bot only straight after `run`; after
a bot's name it is that bot's own argument.

| Exit status | When |
|-------------|------|
| 0 | `list`, or every run ended `DONE` and none stopped early |
| 1 | A run ended `FAILED`, `CANCELLED` or `DECLINED`, or stopped early, each with a line saying why; or the bot could not start |
| 2 | A bad command line |

## Accounts and the stop page

Bots on one account share one login and one budget: a second login over a bot password session is an error,
and requests are paced per account, so different accounts do not hold each other back.

A bot naming an `account` logs in only with the credentials under `KWIKIBOT_<ACCOUNT>_`: `OAUTH_TOKEN`; the
four `OAUTH_CONSUMER_KEY`, `OAUTH_CONSUMER_SECRET`, `OAUTH_ACCESS_TOKEN` and `OAUTH_ACCESS_SECRET`; or
`ACCOUNT`, `BOT_NAME` and `PASSWORD`. Its run fails if they are not there, or if it is told to save as an
account outside the bot group without `--trial`.

A host that keeps its bots' credentials itself, rather than in `kwikibot.toml` and the environment, gives
them in code: `fleetMain(args, bots, credentials = { account, endpoint -> … })`, or `Accounts(config) {
account, endpoint -> … }` for a `Fleet` of its own. It is asked for each account on each wiki, `null` being
the default account, and answers `null` to refuse that account on that wiki, so nothing is sent there. Wikis
an account opens with the same login share one session, and a login is never sent to a wiki it was not
given for. When an account's credentials change, `accounts.forget(account)` makes its next run log in again;
a run already going keeps the session it has. In TypeScript, `createAccounts(contact, options, (account,
endpoint) => login, (account, endpoint) => allowed)` gives the login for each wiki, and any answer but `true`
from the last refuses the account there; `accounts.forget(account)` resolves once it is done.

All the bots answer to one stop page, read once a minute however many there are. A run can `ask` a person a
question while the other lanes go on, with one question on screen at a time. In JavaScript, which has one
thread, the lanes take turns at each `await`.

## Embedding a fleet

`Fleet` is the host underneath, for embedding: `start`, `cancel`, `runs` and `events`, knowing nothing of
terminals or storage, so a dashboard or a store of past runs can sit on top. Nothing is kept once the process
ends. In TypeScript, `createFleet` opens one on a wiki, and `idle()` waits until its runs have finished.

A host that keeps runs of its own starts each under its own id, `start(bot, options, arguments, runId)`, and
stores each run from `runs`, which keeps every run's last view with its counts and why it stopped; `events`
is for showing, and may drop events for a slow collector. Whoever answers a run's question is told the run in
`question.runId`, and a `SharedStop`'s `state` says what the stop page last said, when, and why a read
failed.

## Testing a fleet bot

A bot's tests need no fleet. A `RecordingContext` stands in for one, over a [fake wiki](testing.md), and
writes down what the bot said and asked, and each page outcome it handed to `outcomes`:

=== "Kotlin"

    ```kotlin
    val context = RecordingContext(FakeWiki(pages))
    NewsletterBot().run(context)
    println(context.said)
    println(context.pages)
    ```

=== "TypeScript"

    ```typescript
    import { RecordingContext } from "kwikibot/fleet";
    import { createFakeWiki, FakePageService } from "kwikibot/testing";

    const pages = new FakePageService({ pages: { Volcano: "ash" } });
    const recorded = new RecordingContext(createFakeWiki({ pages }));
    await newsletterBot.run(recorded.context);
    console.log(recorded.said, recorded.pages);
    ```
