# Configuration and logging

A bot keeps its settings in a file, `kwikibot.toml`: who the bot is, which wiki it works on, which
account it logs in as, and how fast it goes. `botMain`, `fleetMain`, bot scripts and the `kwikibot`
tool all read it, so the same bot runs on a laptop and on [Toolforge](toolforge.md) without code
changes. The file holds no passwords or tokens, so it can be committed.

## kwikibot.toml

`kwikibot init-config` writes a commented starter file, `kwikibot.toml` in the working directory
(`--out` names another path, and `--force` overwrites an existing file):

```bash
kwikibot init-config
```

The shortest useful file names the bot, the wiki and the account:

```toml
[bot]
name = "MyBot"
version = "1.0"
contact = "https://en.wiktionary.org/wiki/User:MyBot"

[wiki]
lang = "en"
family = "wiktionary"

[login]
account = "MyBot"
botName = "mytask"
```

With this file, the bot password is read from the environment variable `KWIKIBOT_PASSWORD`. A bot
started with `botMain` finds the file, logs in as its account, and hands the bot the wiki and the
configuration:

=== "Kotlin"

    ```kotlin
    fun main(args: Array<String>) = botMain(args) {
        println("${config.bot.name} is logged in as ${wiki.identity.name}")
        0
    }
    ```

=== "TypeScript"

    ```typescript
    import { botMain } from "kwikibot";

    botMain(process.argv.slice(2), async (start) => {
      console.log(`${start.config.bot.name} is logged in as ${start.wiki.user.name}`);
      return 0;
    });
    ```

```bash
export KWIKIBOT_PASSWORD=...
kwikibot config
```

`kwikibot config` prints which file is in effect and what it says, and for each secret, whether the
variable it is read from is set, never its value. [Writing a bot](writing-a-bot.md) covers `botMain`
itself.

### Where the file is looked for

kwikibot takes the first file it finds, in this order:

1. `$KWIKIBOT_CONFIG`
2. the working directory
3. the home directory
4. `$XDG_CONFIG_HOME/kwikibot`, or `~/.config/kwikibot` when that variable is not set
5. `%APPDATA%\kwikibot`

Since `$KWIKIBOT_CONFIG` is searched first, it overrides a file in the working or home directory. A
file found in the working directory is used before the one in your home directory, so a bot in a
checkout uses that checkout's configuration.

A file found in the working directory was not chosen by name, and anyone who can write to that
directory could have put it there. So kwikibot refuses to log in to a `server` such a file names.
To use it with a login, name the file: with `--config` on a `kwikibot` command, by passing its path to
`BotConfig.find` (`findBotConfig` in TypeScript), or by setting `$KWIKIBOT_CONFIG` to its absolute
path. A file that names a Wikimedia wiki with `lang` and `family` needs none of these.

### Reading the file in your own program

A program that builds its own client reads the file the same way `botMain` does, and opens the wiki
it names:

=== "Kotlin"

    ```kotlin
    suspend fun main() {
        val config = BotConfig.find() ?: error("no kwikibot.toml")

        WikiClient(config.toWikiConfig(), config.credentials()).use { client ->
            val wiki = config.connect(client)
            println(wiki.identity.name)
        }
    }
    ```

=== "TypeScript"

    ```typescript
    import { findBotConfig } from "kwikibot/bot";
    import { createClient } from "kwikibot/client";

    const config = findBotConfig();
    if (config == null) throw new Error("no kwikibot.toml");

    const client = createClient(config.bot.contact, {
      ...config.connectOptions(),
      login: config.credentials(),
    });
    const wiki = await config.connect(client);
    console.log(wiki.user.name);
    client.close();
    ```

`find` returns `null` when there is no file on the search path. Given a path, it reads that file,
and fails if it does not exist. `parse` reads TOML from a string, and `searchPath` lists where the
file is looked for:

=== "Kotlin"

    ```kotlin
    val named = BotConfig.find(Path("/srv/mybot/kwikibot.toml"))
    val fromText = BotConfig.parse("[bot]\nname = \"MyBot\"\ncontact = \"https://en.wiktionary.org/wiki/User:MyBot\"\n")
    println(BotConfig.searchPath())
    ```

    `Path` is `kotlinx.io.files.Path`.

=== "TypeScript"

    ```typescript
    import { botConfigSearchPath, findBotConfig, parseBotConfig } from "kwikibot/bot";

    const named = findBotConfig("/srv/mybot/kwikibot.toml");
    const fromText = parseBotConfig('[bot]\nname = "MyBot"\ncontact = "https://en.wiktionary.org/wiki/User:MyBot"\n');
    console.log(botConfigSearchPath());
    ```

    `findBotConfig` and `readBotConfig` need a filesystem, so they work in Node and not in a browser,
    and so does `connectOptions()` for a file with a `[cache]`.

`credentials()` throws when a login is configured and the variable holding its secret is not set,
unless the login is marked `optional`: a bot that quietly goes on anonymously is worse than one that
stops. The message names the variable, never what it holds.

### Sections

| Section | Keys, with their defaults | What it sets |
|---|---|---|
| `[bot]` | `name`, `version` (`"1.0"`), `contact` | The user agent. `name` and `contact` are required |
| `[wiki]` | `lang` (`"en"`) and `family` (`"wiktionary"`), or `server` and `scriptPath` (`"/w"`) | The wiki to work on |
| `[throttle]` | `read` (`"100ms"`), `write` (`"10s"`) | The least time between the starts of two reads, and of two writes |
| `[login]` | `account`, `botName`, `passwordEnv` (`"KWIKIBOT_PASSWORD"`), `optional` (`false`) | A bot password |
| `[oauth]` | `tokenEnv` (`"KWIKIBOT_OAUTH_TOKEN"`), `username`, `optional` | An OAuth 2.0 owner-only token, used in place of `[login]` when its token is set |
| `[oauth1]` | `consumerKeyEnv`, `consumerSecretEnv`, `accessTokenEnv`, `accessSecretEnv`, `username`, `optional` | An OAuth 1.0a owner-only consumer, used in place of `[login]` when its variables are set, and refused beside an `[oauth]` whose token is set |
| `[run]` | `readConcurrency` (4), `writeConcurrency` (1), `readBatch` (1), `guards` | How a run reads and writes |
| `[http]` | `maxConcurrentRequests` (3), `maxIdleConnections` (32), `timeout` (`"60s"`) | The client's connections |
| `[retry]` | `maxRetries` (5), `initialDelay` (`"1s"`), `maxDelay` (`"120s"`), `relogins` (3) | How failed requests and lost sessions are retried |
| `[cache]` | `path` (`"apicache"`), `ttl` (`"12h"`) | Remembers read responses, which is for developing a bot rather than running one. No cache without this section |
| `[fixes.<name>]` | `replacements`, `regex` (`false`), `summary` | A named set of replacements; see [Fix sets](#fix-sets) |
| `[scripts.<name>]` | `arguments` (`[]`) | What `kwikibot run <name>` gives a script before its command line's; see [Script defaults](#script-defaults) |
| top level | `maxlag` (5) | The replication lag, in seconds, above which the wiki should defer requests. 0 sends no `maxlag`, which only makes sense for a self-hosted wiki |

Durations are written `"100ms"`, `"10s"` or `"12h"`. `maxlag` goes above the first section, since
TOML puts every key after a `[section]` header in that section. Without a `[wiki]` section the wiki
is en.wiktionary. `server` is the host of a wiki outside Wikimedia's families, such as
`"wiki.example.org"`, and `scriptPath` is where its `api.php` is.

An unknown key is a warning, not an error, so a file written for a newer version of kwikibot still
runs on an older one.

[Running on Wikimedia wikis](wikimedia.md) explains the pacing and concurrency defaults, and
[Writing a bot](writing-a-bot.md) the edit guards that `guards` turns on (`"all"`, or some of
`"shrink=0.3,blanking,categories,balance"`).

### Secrets

The file holds no secrets: it names the environment variables to read them from.

- `[login]` reads the bot password from `passwordEnv`, `KWIKIBOT_PASSWORD` unless it says otherwise.
- `[oauth]` reads the token from `tokenEnv`, `KWIKIBOT_OAUTH_TOKEN` unless it says otherwise, and is
  used in place of `[login]` only when that token is set.
- `[oauth1]` reads four, `KWIKIBOT_OAUTH_CONSUMER_KEY`, `KWIKIBOT_OAUTH_CONSUMER_SECRET`,
  `KWIKIBOT_OAUTH_ACCESS_TOKEN` and `KWIKIBOT_OAUTH_ACCESS_SECRET` unless it says otherwise.

```toml
[oauth]
tokenEnv = "MYBOT_TOKEN"
username = "MyBot"
```

[Opening a wiki](opening-a-wiki.md) says where each kind of credential comes from.

### Applying `[run]` to a run

`botMain` reads `[run]` but does not apply it: a run takes it when the bot hands it the
configuration. A setting the file leaves out keeps the run's own default:

=== "Kotlin"

    ```kotlin
    fun main(args: Array<String>) = botMain(args) {
        val report = wiki.botRun(StopPolicy.NONE) {
            config.applyTo(this)
            source(PageSourceSpec.parse("cat:Volcanoes").pages(wiki))
            transform { page -> Edit(page.text.trim(), "tidying") }
        }
        if (report.clean) 0 else 1
    }
    ```

=== "TypeScript"

    ```typescript
    import { botMain } from "kwikibot";
    import { parsePageSource } from "kwikibot/bot";

    botMain(process.argv.slice(2), async (start) => {
      const report = await start.wiki.botRun({
        source: parsePageSource("cat:Volcanoes"),
        transform: (page) => ({ text: page.text.trim(), summary: "tidying" }),
        config: start.config,
      });
      return report.failed > 0 ? 1 : 0;
    });
    ```

What the run sets itself comes after the file, and wins.

### Fix sets

A fix set is a list of replacements kept under a name, `[fixes.<name>]`, which the bundled `replace` script
makes with `--fix <name>`. Each replacement is a pair, what to find and what to put in its place, and they are
made in order. Without `regex = true` both are taken as written; with it, what to find is a regular
expression, and the replacement may name its groups as `$1`. TOML's single-quoted strings keep backslashes
as written:

```toml
[fixes.typos]
summary = "Fixing common typos"
replacements = [
    ["teh", "the"],
    ["recieve", "receive"],
]

[fixes.ordinals]
regex = true
replacements = [['\b(\d+)(st|nd|rd|th)\b', "$1<sup>$2</sup>"]]
```

```bash
kwikibot run replace --fix typos --fix ordinals "cat:Pages with typos"
```

`--fix` may be given several times, and beside `--from` and `--to`, which are made after the fix sets. The
edit summary is `--summary`, or the sets' `summary`, or one the script writes. A set with no replacement, a
replacement that is not a pair or finds nothing, or with `regex = true` a pattern that is not a regular
expression, makes the file invalid.

A bot of your own reads a set with `fix`:

```kotlin
fun main(args: Array<String>) = botMain(args) {
    val typos = config.fix("typos") ?: error("kwikibot.toml has no [fixes.typos]")
    val report = wiki.botRun(options.stopPolicy(wiki)) {
        options.applyTo(this, wiki)
        source(PageSourceSpec.parse("cat:Pages with typos").pages(wiki))
        transform { page ->
            val code = typos.patterns().fold(Wikitext.parse(page.text)) { code, [pattern, to] ->
                code.replaceText(pattern, to)
            }
            Edit(code.serialize(), typos.summary ?: "Fixing typos")
        }
    }
    if (report.clean) 0 else 1
}
```

`patterns()` gives each replacement as a `Regex` and the replacement to hand `replaceText` or
`Regex.replace`, escaped when the set is not `regex`.

### Script defaults

`[scripts.<name>]` holds the arguments `kwikibot run <name>` gives a script before the ones on its command
line. The name is a bundled script's, or a script file's without `.bot.kts`, so `[scripts.mybot]` is for
`kwikibot run mybot.bot.kts`:

```toml
[scripts.replace]
arguments = ["--fix", "typos", "--stop-page", "User:MyBot/Stop", "--limit", "500"]
```

```bash
kwikibot run replace "cat:Pages with typos" --limit 50 --save
```

runs `replace --fix typos --stop-page User:MyBot/Stop --limit 500 "cat:Pages with typos" --limit 50 --save`:
the command line comes last, so where an option is given twice, its value there wins. `kwikibot run` says on
standard error which arguments the file gave, and `kwikibot config` lists every fix set and script default.
`scriptArguments(name)` reads them in Kotlin.

Saving is asked for on the command line each time: a file whose `[scripts]` give `--save` or `--trial` is
invalid. A file found in the working directory may not name a file for a script to write to, with
`--diff-log`, `--skip-log`, `--state` or `--report`, for the same reason it may not send a login to a server
of its own: anyone who can write to that directory could have put it there, and named a file of yours. Name
the file with `$KWIKIBOT_CONFIG`, or pass it to `BotConfig.find`, to use it anyway.

## Logging

The library logs through [kotlin-logging](https://github.com/oshai/kotlin-logging), each line under
the name of the class that logs it, such as `com.fenakhay.kwikibot.net.auth.LoginManager`. The
names are the same on every platform. Where the lines go is not:

| Platform | Where the lines go |
|---|---|
| JVM | SLF4J, which drops them until you add a binding |
| macOS | The unified log, from `INFO` up |
| Linux and Windows | Standard output, errors to standard error, from `INFO` up |
| JavaScript and the npm package | The console, from `INFO` up |

On the JVM, pick a binding, such as `org.slf4j:slf4j-simple:2.0.20`, which writes to standard error:

```kotlin
dependencies {
    runtimeOnly("org.slf4j:slf4j-simple:2.0.20")
}
```

`-Dorg.slf4j.simpleLogger.defaultLogLevel=warn` on the `java` command line then keeps it to
warnings and errors.

Outside the JVM, the level is set in code. To keep the library to warnings and errors:

=== "Kotlin"

    ```kotlin
    KotlinLoggingConfiguration.direct.logLevel = Level.WARN
    ```

    This is for Kotlin compiled to JavaScript, and for native code that uses `DirectLoggerFactory`,
    the default on Linux and Windows (see below for macOS). On the JVM, the SLF4J binding sets the
    level.

=== "TypeScript"

    ```typescript
    import { setLogLevel } from "kwikibot/client";

    setLogLevel("warn");
    ```

    `setLogLevel` takes `"trace"`, `"debug"`, `"info"` (the default), `"warn"`, `"error"` or
    `"off"`, and holds for every wiki in the process. `logLevel()` reads it back.

### Logging to standard error on native

!!! note "Kotlin only"
    This is for a native binary built from Kotlin. The npm package logs to the console, and has no
    appender to set.

A command-line bot on macOS, Linux or Windows usually wants its log on standard error, out of the
way of what it prints. In `nativeMain`, with `io.github.oshai:kotlin-logging:8.0.4` as a
dependency of your own:

```kotlin
@OptIn(ExperimentalForeignApi::class)
object StandardError : Appender {
    override fun log(loggingEvent: KLoggingEvent) {
        fputs(KotlinLoggingConfiguration.direct.formatter.formatMessage(loggingEvent) + "\n", stderr)
    }
}

fun quietLogging() {
    KotlinLoggingConfiguration.loggerFactory = DirectLoggerFactory
    KotlinLoggingConfiguration.direct.logLevel = Level.WARN
    KotlinLoggingConfiguration.direct.appender = StandardError
}
```

`DirectLoggerFactory` is already the default on Linux and Windows; macOS needs it set.

### The startup line

kotlin-logging prints a line of its own when it starts.
`KotlinLoggingConfiguration.logStartupMessage = false` turns it off, as does
`KOTLIN_LOGGING_STARTUP_MESSAGE=false` in the environment. The npm package, the `kwikibot` tool and
`botMain` turn it off themselves, unless that variable is set; a bot that logs before calling `botMain`
still sees it.
