# Compatibility

kwikibot works with Wikimedia's wikis as they run today and with MediaWiki 1.39 and newer. This
page says how far each is tested, how kwikibot keeps up with what MediaWiki deprecates, and how
kwikibot's own API changes between releases.

## MediaWiki versions

| MediaWiki | |
|---|---|
| Wikimedia production, the weekly `-wmf` builds | Supported. The live tests read from it, and the record of its API is checked weekly. |
| The current LTS and the latest release, 1.43 and 1.46 today | Supported. CI starts each in Docker and runs `LocalWikiTest` against it, failing on any warning the wiki gives. |
| 1.39 to 1.42 | Supported, not tested in CI. A value MediaWiki has since renamed is sent the way the wiki takes it. Before 1.41, opening a wiki draws one harmless warning, for a site property the release does not have. |
| Older than 1.39 | Not supported. Opening one logs a warning instead of refusing. |

To see which release a wiki runs:

=== "Kotlin"

    ```kotlin
    println(wiki.info.version)
    ```

=== "TypeScript"

    ```typescript
    console.log(wiki.mediaWikiVersion);
    ```

Both give the version the wiki reports, such as `1.48.0-wmf.1`.

The library checks a version number only where it cannot ask the wiki. A renamed value is chosen
from the wiki's `paraminfo` instead, so a third-party wiki on an old release is handled the same
way as Wikimedia's weekly builds.

## MediaWiki's deprecations

kwikibot looks for them in three places:

- Before sending a value MediaWiki has renamed, kwikibot asks the wiki which spellings it accepts
  and sends the first one it has not deprecated.
- A response that uses something deprecated carries a warning with the code `deprecation`. Every
  warning goes to the client's `onWarning`, which by default logs each distinct one once,
  deprecations at `WARN`. kwikibot avoids deprecated values, so a deprecation warning means
  something needs fixing.
- `api-surface.tsv` records the API of five Wikimedia wikis, and the build checks every value
  kwikibot sends against it. A weekly job compares the file with the wikis and reports what
  changed, marking anything kwikibot uses.

A bot can take the warnings itself, for example to count deprecations or stop on them:

=== "Kotlin"

    ```kotlin
    val config = WikiConfig(
        userAgent = UserAgent("MyBot", "1.0", "https://en.wiktionary.org/wiki/User:MyBot"),
        onWarning = { request, warning ->
            if (warning.isDeprecation) println("action=${request.action}: $warning")
        },
    )
    ```

=== "TypeScript"

    ```typescript
    import { connectWith } from "kwikibot";

    const wiki = await connectWith("en.wiktionary.org", contact, {
      onWarning: (warning) => {
        if (warning.isDeprecation) console.warn(`deprecated: ${warning.module}: ${warning.text}`);
      },
    });
    ```

`isDeprecation` is read from the warning's code, not its text, which is in the wiki's own language.
For a test against a real wiki, `FailOnDeprecation` in `kwikibot-testkit` (`failOnDeprecation()`
in TypeScript) fails any request that draws a deprecation; see [Testing a bot](../guides/testing.md).

### kwikibot's enum entries

When MediaWiki deprecates the value behind one of kwikibot's enum entries, the entry is marked
`@Deprecated` with its replacement, and keeps working because it is sent as the replacement. When
the value is gone from every reference wiki, the deprecation becomes an error, and the entry is
removed at the next major release. Every message has the same form:

```
MediaWiki 1.46 (T319141) deprecated parse prop=sections; use TOC_DATA. Deprecated since kwikibot 1.2.0.
```

## kwikibot's own API

Kotlin's [ABI validation](https://kotlinlang.org/docs/gradle-binary-compatibility-validation.html)
records the public API of every published module, in `*/api/*.api` for the JVM and
`*/api/*.klib.api` for the other platforms, and the build fails on any change it does not expect.
The npm package's TypeScript definitions are recorded the same way, in
`kwikibot-js/api/npm/`, and the build fails when the package's exports differ from them.
So a change to either API shows up as a diff before it can reach a release.

An API that kwikibot replaces is deprecated first, with a message naming its replacement and the
release it is deprecated since, and keeps working until the next major release removes it.
[The changelog](changelog.md) lists every release's changes, its deprecations and what is pending
removal. 1.4.0, the release that made kwikibot multiplatform, breaks compatibility with 1.3 despite
its number; the changelog says how.
