# Quick start

This page reads a page from English Wiktionary, parses its wikitext, and then saves an edit to a
page of your own. It assumes the library is already a dependency: [Installing](installing.md) has
the Gradle coordinates and the npm package.

## Read and parse a page

=== "Kotlin"

    ```kotlin
    import com.fenakhay.kwikibot.client.Family
    import com.fenakhay.kwikibot.client.WikiClient
    import com.fenakhay.kwikibot.client.WikiConfig
    import com.fenakhay.kwikibot.model.LangCode
    import com.fenakhay.kwikibot.net.UserAgent
    import com.fenakhay.kwikibot.wikitext.Wikitext

    suspend fun main() {
        val config = WikiConfig(UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"))

        WikiClient(config).use { client ->
            val wiki = client.wiki(LangCode("en"), Family.WIKTIONARY)
            val page = wiki.pages.content(wiki.ref("volcano")) ?: return

            val code = Wikitext.parse(page.text)
            println("${page.ref.title} at revision ${page.revisionId}")
            println("${code.templates().size} templates, ${code.wikilinks().size} links")
            for (template in code.templates("col")) {
                println(template.parameters.drop(1).map { it.value.text.trim() })
            }
        }
    }
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";

    const wiki = await connect("en.wiktionary.org", "https://en.wiktionary.org/wiki/User:MyBot");
    const page = await wiki.page("volcano");

    if (page != null) {
      const code = page.wikitext();
      console.log(`${page.title} at revision ${page.revision}`);
      console.log(`${code.templates().length} templates, ${code.links().length} links`);
      for (const template of code.templates("col")) {
        console.log(template.parameters.slice(1).map((parameter) => parameter.value));
      }
    }

    wiki.close();
    ```

It prints the page's revision, how many templates and links it holds, and the terms listed in each
`{{col}}` template, the first parameter (the language code) left out:

```
volcano at revision 93733515
287 templates, 15 links
[hypervolcano, paleovolcano, pneumonoultramicroscopicsilicovolcanoconiosis, vog, volcanist, …]
```

What each step does:

- The user agent is required, and its contact must be somewhere the wiki's operators can reach
  you: Wikimedia blocks requests without one. In Kotlin it is the `UserAgent` in `WikiConfig`; in
  TypeScript it is `connect`'s second argument, a URL or email address.
- Opening the wiki reads its namespaces and settings. In Kotlin a `WikiClient` holds the
  connections and hands out a `Wiki` for each site; `use` closes it at the end. In TypeScript,
  `connect` gives the `Wiki` directly and `close` ends it.
- Reading a page that does not exist gives `null`, which the example checks for.
- Reading needs no account, and parsing touches no network: `Wikitext.parse` in Kotlin and
  `page.wikitext()` (or `parse(text)`) in TypeScript work on the text alone.

## Save an edit

Saving needs an account. The quick way to get one for a bot is a bot password from
[Special:BotPasswords](https://www.mediawiki.org/wiki/Manual:Bot_passwords), with the grants
"High-volume (bot) access" and "Edit existing pages". Keep it out of the source and out of shell
history, in environment variables; `read -s` asks for the password without echoing it:

```bash
export KWIKIBOT_ACCOUNT=MyBot KWIKIBOT_BOT_NAME=task
read -rs KWIKIBOT_PASSWORD && export KWIKIBOT_PASSWORD
```

`KWIKIBOT_ACCOUNT` is the account name alone; kwikibot adds `@task` itself. With none of the
variables set, the wiki opens anonymously. The example edits a
page in your own user space on test.wikipedia.org, a wiki kept for trying things:

=== "Kotlin"

    ```kotlin
    import com.fenakhay.kwikibot.client.WikiClient
    import com.fenakhay.kwikibot.client.WikiConfig
    import com.fenakhay.kwikibot.model.edit.EditOutcome
    import com.fenakhay.kwikibot.net.UserAgent
    import com.fenakhay.kwikibot.net.auth.Credentials
    import com.fenakhay.kwikibot.net.transport.ApiEndpoint

    suspend fun main() {
        val config = WikiConfig(UserAgent("MyBot", "1.0", "https://test.wikipedia.org/wiki/User:MyBot"))

        WikiClient(config, Credentials.fromEnvironment()).use { client ->
            val wiki = client.wiki(ApiEndpoint("test.wikipedia.org"))
            val page = wiki.pages.content(wiki.ref("User:MyBot/sandbox")) ?: return

            val outcome = wiki.pages.edit(page.ref) {
                text = page.text + "\n\nTesting kwikibot."
                summary = "testing kwikibot"
                baseRevision = page.revisionId
            }

            when (outcome) {
                is EditOutcome.Saved -> println("saved as ${outcome.revision}")
                is EditOutcome.NoChange -> println("already done")
                is EditOutcome.Refused -> println("refused: ${outcome.detail}")
            }
        }
    }
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";
    import { credentialsFromEnvironment } from "kwikibot/client";

    const login = credentialsFromEnvironment();
    const wiki = await connect("test.wikipedia.org", "https://test.wikipedia.org/wiki/User:MyBot", login);
    const page = await wiki.page("User:MyBot/sandbox");

    if (page != null) {
      const result = await wiki.edit(page.title, page.text + "\n\nTesting kwikibot.", "testing kwikibot", page.revision);
      if (result.status === "saved") console.log(`saved as ${result.revision}`);
      else if (result.status === "unchanged") console.log("already done");
      else console.log(`refused (${result.status}): ${result.detail}`);
    }

    wiki.close();
    ```

The base revision is the revision the new text was computed from. It lets the wiki refuse the save
if somebody else edited the page since it was read; without it, the later edit silently wins.

A refusal, such as an edit conflict, a protected page or a rate limit, comes back as the result of
the edit: an `EditOutcome.Refused` in Kotlin, a `status` naming the refusal in TypeScript. The code
decides what to do with it, and nothing is thrown. Failures that are not about the edit, such as a
wiki that cannot be reached, are thrown: a `WikiError` in Kotlin, a rejected promise in TypeScript.

## Next

- [Opening a wiki](../guides/opening-a-wiki.md): other wikis, OAuth, throttling.
- [Reading and editing](../guides/reading-and-editing.md): every kind of refusal, listings, files.
- [Wikitext](../guides/wikitext.md): templates, sections, tables and edits that change only what
  they touch.
- [Writing a bot](../guides/writing-a-bot.md): runs over many pages that are dry runs until told
  to save, with a stop page and `{{nobots}}`.
