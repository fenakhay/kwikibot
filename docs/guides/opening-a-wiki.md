# Opening a wiki

Everything a bot does goes through an open wiki. Opening one logs in, if there are credentials, and
reads the site's namespaces and settings, so that later calls know how titles and wikitext work on
that wiki.

## Opening one wiki

=== "Kotlin"

    ```kotlin
    val config = WikiConfig(UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"))

    WikiClient(config).use { client ->
        val wiki = client.wiki(LangCode("en"), Family.WIKTIONARY)
        println(wiki.identity.name)
    }
    ```

=== "TypeScript"

    ```typescript
    import { connect } from "kwikibot";

    const contact = "https://en.wiktionary.org/wiki/User:MyBot";
    const wiki = await connect("en.wiktionary.org", contact);

    console.log(wiki.identity.name);
    wiki.close();
    ```

The user agent names the bot and gives a URL or email address where the wiki's operators can reach
you, which Wikimedia's user-agent policy asks for. In TypeScript the second argument of `connect` is
that contact, and the library builds the user agent from it.

A `WikiClient` holds the connections, the login and the pacing, and hands out a `Wiki` for each
site it opens; `use` closes the client at the end of the block. `connect` opens a single wiki with
connections of its own, and `close` releases them. `wiki.identity` says who the wiki
thinks you are; without credentials that is an anonymous session.

## Opening several wikis

=== "Kotlin"

    ```kotlin
    val config = WikiConfig(
        userAgent = UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"),
        throttle = Throttle(read = 100.milliseconds, write = 10.seconds),
    )

    WikiClient(config, Credentials.fromEnvironment()).use { client ->
        val wiktionary = client.wiki(LangCode("en"), Family.WIKTIONARY)
        val wikidata = client.wiki(ApiEndpoint("www.wikidata.org"))
        val yours = client.wiki(ApiEndpoint("wiki.example.org", scriptPath = "/w"))
    }
    ```

=== "TypeScript"

    ```typescript
    import { connectWith } from "kwikibot";
    import { createClient, credentialsFromEnvironment, UserAgent } from "kwikibot/client";
    import { FAMILY_WIKTIONARY } from "kwikibot/titles";

    const contact = "https://en.wiktionary.org/wiki/User:MyBot";
    const client = createClient(contact, {
      userAgent: new UserAgent("MyBot", "1.0", contact),
      throttle: { read: 100, write: 10_000 },
      login: credentialsFromEnvironment(),
    });

    const wiktionary = await client.wikiOf("en", FAMILY_WIKTIONARY);
    const wikidata = await client.wiki("www.wikidata.org");
    client.close();

    const yours = await connectWith("wiki.example.org", contact, { scriptPath: "/w" });
    ```

The wikis of one client share its connections, its login and its throttle, so a pause that one wiki
asks for holds back requests to the others. The throttle is the least time between the starts of two
reads and of two writes; in TypeScript it is in milliseconds.

`Family` names the Wikimedia projects: Wikipedia, Wiktionary, Wikisource, Wikiquote, Wikibooks,
Wikinews, Wikiversity, Wikivoyage, Commons, Wikidata, Meta, mediawiki.org and test.wikipedia.org. In
TypeScript they are the constants `FAMILY_WIKIPEDIA`, `FAMILY_WIKTIONARY` and so on, and
`connectFamily(language, family, contact, options)` opens one without a client.

Any other wiki is an `ApiEndpoint` in Kotlin, and a server with a `scriptPath` in TypeScript: the path
`api.php` sits under, `"/w"` as on Wikimedia's wikis unless given. A client's `scriptPath` option
applies to every wiki it opens, so a third-party wiki with a different path is opened with
`connectWith`, as above, or with a client of its own.

When all you have is a URL, `ApiDetector.discover` in Kotlin and `detect(url, contact)` in
TypeScript find its `api.php` from what the page advertises in its head. That is what
[`kwikibot detect`](cli.md) does.

## Credentials

| | Kotlin | TypeScript | For | Where it comes from |
|---|---|---|---|---|
| Bot password | `Credentials.BotPassword(account, botName, password)` | `new BotPassword(account, botName, password)` | Most bots | [Special:BotPasswords](https://www.mediawiki.org/wiki/Manual:Bot_passwords) on the wiki. `account` is the account name alone; kwikibot adds `@botName` itself |
| OAuth 2 | `Credentials.OAuth2(accessToken)` | `new OAuth2(accessToken)` | A bot that runs as its owner and never asks anyone else to log in | An [owner-only OAuth 2 consumer](https://www.mediawiki.org/wiki/OAuth/Owner-only_consumers), proposed at [Special:OAuthConsumerRegistration](https://meta.wikimedia.org/wiki/Special:OAuthConsumerRegistration/propose/oauth2) on Meta. The token is shown once |
| OAuth 1.0a | `Credentials.OAuth1(consumerKey, consumerSecret, accessToken, accessSecret)` | `new OAuth1(consumerKey, consumerSecret, accessToken, accessSecret)` | The same, for a tool or consumer that only has OAuth 1.0a | An [owner-only OAuth 1.0a consumer](https://www.mediawiki.org/wiki/OAuth/Owner-only_consumers), proposed at [Special:OAuthConsumerRegistration](https://meta.wikimedia.org/wiki/Special:OAuthConsumerRegistration/propose/oauth1) on Meta. The four values are shown once |
| Anonymous | `Credentials.Anonymous` | no `login` | Reading | The default |

In Kotlin the credentials are the second argument of `WikiClient`. In TypeScript they are the third
argument of `connect`, or the `login` option of `connectWith` and `createClient`. `OAuth2` and
`OAuth1` are kinds of `BotPassword` there, so either goes wherever a bot password does.

=== "Kotlin"

    ```kotlin
    val credentials = Credentials.BotPassword("MyBot", "task", System.getenv("MYBOT_PASSWORD"))

    WikiClient(config, credentials).use { client ->
        val wiki = client.wiki(LangCode("en"), Family.WIKIPEDIA)
        println(wiki.identity.name)
    }
    ```

=== "TypeScript"

    ```typescript
    import { BotPassword, connect } from "kwikibot";

    const contact = "https://en.wikipedia.org/wiki/User:MyBot";
    const login = new BotPassword("MyBot", "task", process.env.MYBOT_PASSWORD ?? "");
    const wiki = await connect("en.wikipedia.org", contact, login);

    console.log(wiki.identity.name);
    wiki.close();
    ```

### Bot passwords

Give a bot password the grants "High-volume (bot) access" and "Edit existing pages", and whatever
else the bot does, such as creating, moving or uploading. Without the first, even a flagged account
logs in without the `bot` and `apihighlimits` rights: its edits are not marked as a bot's, and a
query names at most 50 pages instead of 500.

### OAuth 2

An OAuth 2 token goes on every request as a bearer header, with no login round trip. The client
keeps the session cookies the wiki sets and sends them back with the token, which Wikimedia asks of
owner-only tokens so that the account's own rate limit applies. Cookies are kept per client, so each
account needs a client of its own.

### OAuth 1.0a

An OAuth 1.0a consumer needs no login round trip either. Every request is signed with HMAC-SHA1, as
[RFC 5849](https://www.rfc-editor.org/rfc/rfc5849) says, and the signature goes in an
`Authorization: OAuth` header.

=== "Kotlin"

    ```kotlin
    val credentials = Credentials.OAuth1(
        consumerKey = System.getenv("KWIKIBOT_OAUTH_CONSUMER_KEY"),
        consumerSecret = System.getenv("KWIKIBOT_OAUTH_CONSUMER_SECRET"),
        accessToken = System.getenv("KWIKIBOT_OAUTH_ACCESS_TOKEN"),
        accessSecret = System.getenv("KWIKIBOT_OAUTH_ACCESS_SECRET"),
    )
    WikiClient(config, credentials).use { client -> client.wiki(endpoint) }
    ```

=== "TypeScript"

    ```typescript
    import { connectWith, OAuth1 } from "kwikibot";

    const login = new OAuth1(
      process.env.KWIKIBOT_OAUTH_CONSUMER_KEY ?? "",
      process.env.KWIKIBOT_OAUTH_CONSUMER_SECRET ?? "",
      process.env.KWIKIBOT_OAUTH_ACCESS_TOKEN ?? "",
      process.env.KWIKIBOT_OAUTH_ACCESS_SECRET ?? "",
    );
    const wiki = await connectWith("en.wikipedia.org", contact, { login });
    ```

The signature covers the method, the URL and every query and form parameter, but not a multipart
body, so an upload is signed too. Each attempt at a request gets a nonce and a timestamp of its own,
so a retry is signed afresh. The two secrets only key the signature and are never sent; a response
cache keeps the account apart by a digest of the consumer key and the access token.

The wiki checks the signature against its own `$wgServer` and the path it was asked for, so a proxy
in front of it that rewrites either breaks it.

### Reading credentials from the environment

Keep secrets out of source and out of shell history. `Credentials.fromEnvironment()` in Kotlin and
`credentialsFromEnvironment()` in TypeScript read the login from environment variables:

=== "Kotlin"

    ```kotlin
    WikiClient(config, Credentials.fromEnvironment()).use { client ->
        val wiki = client.wiki(LangCode("en"), Family.WIKTIONARY)
        println(wiki.identity.name)
    }
    ```

=== "TypeScript"

    ```typescript
    import { connectWith } from "kwikibot";
    import { credentialsFromEnvironment } from "kwikibot/client";

    const login = credentialsFromEnvironment();
    const wiki = await connectWith("en.wiktionary.org", contact, { login });

    console.log(wiki.identity.name);
    wiki.close();
    ```

They read `KWIKIBOT_OAUTH_TOKEN`, or else `KWIKIBOT_OAUTH_CONSUMER_KEY`,
`KWIKIBOT_OAUTH_CONSUMER_SECRET`, `KWIKIBOT_OAUTH_ACCESS_TOKEN` and `KWIKIBOT_OAUTH_ACCESS_SECRET`, or
else `KWIKIBOT_ACCOUNT`, `KWIKIBOT_BOT_NAME` and `KWIKIBOT_PASSWORD`. `KWIKIBOT_ACCOUNT` is also the
username of either kind of OAuth. A different prefix than `KWIKIBOT` can be passed as the first
argument.

With none of them set, Kotlin gives `Anonymous` and TypeScript gives `null`, which a bot that must
log in can check for; in a browser, which has no environment, it is always `null`. With some but not
all of a group set, they fail instead of guessing. An OAuth 2 token and any of the OAuth 1.0a
variables set together fail too, since nothing says which was meant. The message names the
variables, never what they hold. In TypeScript none of a login's secrets shows in `JSON.stringify`,
`util.inspect`, a spread or what a listener hears.

This is for a program that builds its own client. `botMain` and the `kwikibot` tool take the
account from `kwikibot.toml`, which names the variable to read a secret from instead of holding it
(see [Configuration](configuration.md)).

## Sessions that end

Every request from a logged-in client asserts its account. When the wiki ends the session, the
client logs back in and repeats the request, so the bot never carries on anonymously. It does so up
to `WikiConfig.relogins` times in ten minutes, 3 unless given; in TypeScript the option is
`relogins` on `connectWith` and `createClient`, and a listener's `onRelogin` hears each one.
