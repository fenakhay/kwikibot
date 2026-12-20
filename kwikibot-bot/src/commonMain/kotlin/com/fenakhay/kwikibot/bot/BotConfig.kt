package com.fenakhay.kwikibot.bot

import com.akuleshov7.ktoml.Toml
import com.akuleshov7.ktoml.TomlInputConfig
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.client.Family
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.cache.DiskCache
import com.fenakhay.kwikibot.net.cache.ResponseCache
import com.fenakhay.kwikibot.net.environmentVariable
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.HttpSettings
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.time.Duration
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.bot.BotConfig")

/** The flags `[scripts.<name>]` may not give, since saving is asked for on the command line each time. */
private val SAVING_FLAGS = setOf("--save", "--trial")

/** The flags that name a file a run writes to. */
private val WRITING_FLAGS = setOf("--diff-log", "--skip-log", "--state", "--report")

/**
 * A bot's configuration, read from a TOML file into an immutable value.
 *
 * Declarative rather than executable: the file cannot run code, and the worst a malformed one can do is fail
 * to parse.
 *
 * Passwords and tokens are not stored here. The file names an environment variable to read each from, so a
 * configuration can be committed, shared and diffed without a credential in it.
 *
 * ```toml
 * [bot]
 * name = "FenaBot"
 * version = "1.0"
 * contact = "https://en.wiktionary.org/wiki/User:FenaBot"
 *
 * [wiki]
 * lang = "en"
 * family = "wiktionary"
 *
 * [login]
 * account = "FenaBot"
 * botName = "compounds"
 * passwordEnv = "KWIKIBOT_PASSWORD"
 *
 * [run]
 * readConcurrency = 8
 * readBatch = 50
 *
 * [http]
 * maxConcurrentRequests = 3
 *
 * [fixes.typos]
 * summary = "Fixing typos"
 * replacements = [["teh", "the"], ["recieve", "receive"]]
 *
 * [scripts.replace]
 * arguments = ["--fix", "typos"]
 * ```
 *
 * An unknown key is logged as a warning, not an error, so a configuration written for a newer version still
 * runs on an older one.
 *
 * @param bot how the bot identifies itself.
 * @param wiki which wiki to work on unless a command says otherwise.
 * @param throttle how fast requests may go out.
 * @param login a bot-password login, or `null`.
 * @param cache where read responses are remembered; absent means they are not.
 * @param maxlag the replication lag above which a wiki should defer our requests, in seconds. Wikimedia asks
 *   bots for 5. Zero means send no `maxlag` at all, which only makes sense for a self-hosted wiki.
 * @param oauth an OAuth 2.0 login, or `null`. Used in place of [login] when both are given and its token is
 *   set.
 * @param run how a bot run reads and writes, for [applyTo].
 * @param http how many connections the client keeps to the wiki, and how long a request may take.
 * @param retry how failed requests and lost sessions are retried.
 * @param oauth1 an OAuth 1.0a login, or `null`. Used in place of [login] when both are given and its
 *   variables are set. Set beside [oauth] with both logins' variables set, it is refused, since nothing says
 *   which was meant.
 * @param fixes named sets of replacements, `[fixes.<name>]`, which `kwikibot run replace --fix <name>` makes
 *   and [fix] gives a bot.
 * @param scripts the arguments `kwikibot run <name>` gives a script before those on its command line,
 *   `[scripts.<name>]`; see [scriptArguments].
 */
@Serializable
public data class BotConfig(
    val bot: BotIdentity,
    val wiki: WikiSelection = WikiSelection(),
    val throttle: ThrottleSettings = ThrottleSettings(),
    val login: LoginSettings? = null,
    val cache: CacheSettings? = null,
    val maxlag: Int = DEFAULT_MAXLAG,
    val oauth: OAuthSettings? = null,
    val run: RunSettings = RunSettings(),
    val http: HttpSection = HttpSection(),
    val retry: RetrySettings = RetrySettings(),
    @IntroducedAt("1.5.0") val oauth1: OAuth1Settings? = null,
    @IntroducedAt("1.6.0") val fixes: Map<String, FixSet> = emptyMap(),
    @IntroducedAt("1.6.0") val scripts: Map<String, ScriptDefaults> = emptyMap(),
) {

    /** The set of replacements `[fixes.<name>]` holds, or `null` when the file has none of that name. */
    public fun fix(name: String): FixSet? = fixes[name]

    /**
     * The arguments `[scripts.<name>]` gives the script [name], to go before those on its command line so
     * that those win, or none. [name] is a bundled script's, or a script file's without `.bot.kts`.
     */
    public fun scriptArguments(name: String): List<String> = scripts[name]?.arguments.orEmpty()

    /** The client configuration this file describes. */
    public fun toWikiConfig(): WikiConfig =
        WikiConfig(
            userAgent = UserAgent(bot.name, bot.version, bot.contact),
            throttle = Throttle(read = throttle.readDelay, write = throttle.writeDelay),
            retry = retry.toPolicy(),
            maxlag = maxlag.takeIf { it > 0 },
            cache = cache?.let { DiskCache(Path(it.path), it.timeToLive) } ?: ResponseCache.NONE,
            relogins = retry.relogins,
            http = http.toSettings(),
        )

    /**
     * The credentials this file describes.
     *
     * An OAuth 2.0 token or an OAuth 1.0a consumer wins over a bot password when both are configured and its
     * variables are set. An OAuth 2.0 token and an OAuth 1.0a consumer both set are refused.
     *
     * @throws IllegalStateException if a login is configured but the environment variable holding its secret
     *   is not set, and the login is not marked `optional`. A bot that silently falls back to editing
     *   anonymously is worse than one that stops. Also if an OAuth 1.0a consumer is set only in part, or
     *   beside an OAuth 2.0 token. The message names the variables, never what they hold.
     */
    public fun credentials(environment: (String) -> String? = ::environmentVariable): Credentials {
        oauthCredentials(environment)?.let {
            return it
        }

        val settings = login ?: return Credentials.Anonymous
        val password = environment(settings.passwordEnv)
        if (password.isNullOrBlank()) {
            check(settings.optional) {
                "the environment variable ${settings.passwordEnv} is not set, and the configuration " +
                    "says the password for ${settings.account} is in it"
            }
            log.warn { "${settings.passwordEnv} is not set; the login is optional, so going on anonymously" }
            return Credentials.Anonymous
        }

        return Credentials.BotPassword(settings.account, settings.botName, password)
    }

    /** The OAuth login [oauth] or [oauth1] describes, or `null` to go on to [login]. */
    private fun oauthCredentials(environment: (String) -> String?): Credentials? {
        val consumer = oauth1?.consumer(environment)
        oauth?.let { settings ->
            val token = environment(settings.tokenEnv)
            if (!token.isNullOrBlank()) {
                oauth1?.let { signing ->
                    check(consumer == null) {
                        val variables = signing.variables.joinToString()
                        "${settings.tokenEnv} and the OAuth 1.0a variables ($variables) are both set; set one"
                    }
                }
                return Credentials.OAuth2(token, settings.username)
            }
            check(settings.optional || login != null || consumer != null) {
                "the environment variable ${settings.tokenEnv} is not set, and the configuration says the " +
                    "OAuth token is in it"
            }
        }
        oauth1?.let { settings ->
            check(consumer != null || settings.optional || login != null || oauth != null) {
                "the environment variables ${settings.variables.joinToString()} are not set, and the " +
                    "configuration says the OAuth 1.0a consumer is in them"
            }
        }
        return consumer
    }

    /**
     * Refuses a file found in the working directory that would send a login to a server it names itself, or
     * have a script write to files it names.
     *
     * Anyone who can write to the directory a bot is started in could have put the file there, and it names
     * both the server and the variables the secrets are read from, and could name a file of the operator's
     * for a script's diffs to be added to.
     */
    private fun checkFoundImplicitly() {
        val writing = scripts.entries.firstOrNull { it.value.writesFiles }?.key
        check(writing == null) {
            "$FILE_NAME in the working directory would have $writing write to a file it names; set " +
                "KWIKIBOT_CONFIG to its absolute path, or pass it to BotConfig.find, if you trust it"
        }
        val server = wiki.server ?: return
        check(login == null && oauth == null && oauth1 == null) {
            "$FILE_NAME in the working directory would send a login to $server; set KWIKIBOT_CONFIG to its " +
                "absolute path, or pass it to BotConfig.find, if you trust it"
        }
    }

    /** The family named in the file. */
    public fun family(): Family =
        Family.named(wiki.family)
            ?: error("unknown family '${wiki.family}'; name a Wikimedia project or set wiki.server")

    /** The language code named in the file. */
    public fun language(): LangCode = LangCode(wiki.lang)

    /**
     * Where the wiki's API is: [WikiSelection.server] if the file names one, or the language and family's.
     */
    public fun endpoint(): ApiEndpoint =
        wiki.server?.let { ApiEndpoint(server = it, scriptPath = wiki.scriptPath) }
            ?: family().endpoint(language())

    /**
     * Opens the wiki the file names on [client].
     *
     * Build the client from [toWikiConfig] and [credentials] so its session is the one the file describes.
     */
    public suspend fun connect(client: WikiClient): Wiki = client.wiki(endpoint())

    /**
     * Applies the file's `[run]` settings to a run, leaving whatever the file does not set as the run had it.
     */
    public fun applyTo(builder: BotRunBuilder) {
        run.readConcurrency?.let { builder.readConcurrency = it }
        run.writeConcurrency?.let { builder.writeConcurrency = it }
        run.readBatch?.let { builder.readBatch = it }
        run.guards?.let { if (!builder.guards.active) builder.guards = EditGuards.parse(it) }
    }

    /** How the bot identifies itself. Required by the Wikimedia user-agent policy. */
    @Serializable
    public data class BotIdentity(
        /** The bot's name, which goes in the user agent. */
        val name: String,
        /** Its version, so an operator can tell two runs apart. */
        val version: String = "1.0",
        /** A URL or address an operator can be reached at. Not optional in practice. */
        val contact: String,
    )

    /**
     * Which wiki to work on unless a command says otherwise.
     *
     * @param lang the language code of the wiki to work on.
     * @param family its project family.
     * @param server the host of a wiki outside Wikimedia's families, such as `wiki.example.org`. When set,
     *   [lang] and [family] are not used to find the wiki.
     * @param scriptPath where [server] keeps `api.php`.
     */
    @Serializable
    public data class WikiSelection(
        val lang: String = "en",
        val family: String = "wiktionary",
        val server: String? = null,
        val scriptPath: String = "/w",
    )

    /** How fast requests may go out. */
    @Serializable
    public data class ThrottleSettings(
        /** Between reads, as a duration: `100ms`. */
        val read: String = "100ms",
        /** Between writes. Ten seconds is the conventional bot pace on Wikimedia wikis. */
        val write: String = "10s",
    ) {
        internal val readDelay: Duration
            get() = Duration.parse(read)

        internal val writeDelay: Duration
            get() = Duration.parse(write)
    }

    /**
     * Where the account name lives, and where its password does not.
     *
     * @param account the account name, without the bot-password suffix.
     * @param botName the bot password's own name.
     * @param passwordEnv the name of an environment variable holding the bot password. The password itself is
     *   deliberately not a field: a configuration file gets committed.
     * @param optional whether a run may go on anonymously when [passwordEnv] is not set. Off by default, so a
     *   bot that meant to log in stops instead.
     */
    @Serializable
    public data class LoginSettings(
        val account: String,
        @SerialName("botName") val botName: String,
        val passwordEnv: String = "KWIKIBOT_PASSWORD",
        val optional: Boolean = false,
    )

    /**
     * An OAuth 2.0 login: an owner-only consumer's access token, which needs no login round trip.
     *
     * @param tokenEnv the name of an environment variable holding the access token.
     * @param username the account the token belongs to, for the user agent and the logs.
     * @param optional whether a run may go on without it when [tokenEnv] is not set.
     */
    @Serializable
    public data class OAuthSettings(
        val tokenEnv: String = "KWIKIBOT_OAUTH_TOKEN",
        val username: String? = null,
        val optional: Boolean = false,
    )

    /**
     * An OAuth 1.0a login: an owner-only consumer's key and secret, and the access token and secret issued
     * with it, each read from an environment variable and none from the file. Every request is signed, with
     * no login round trip.
     *
     * @param consumerKeyEnv the name of an environment variable holding the consumer key.
     * @param consumerSecretEnv the name of one holding the consumer secret.
     * @param accessTokenEnv the name of one holding the access token.
     * @param accessSecretEnv the name of one holding the access secret.
     * @param username the account the consumer belongs to, for the logs.
     * @param optional whether a run may go on without it when none of the four is set. One set in part is
     *   always a mistake.
     */
    @Serializable
    public data class OAuth1Settings(
        val consumerKeyEnv: String = "KWIKIBOT_OAUTH_CONSUMER_KEY",
        val consumerSecretEnv: String = "KWIKIBOT_OAUTH_CONSUMER_SECRET",
        val accessTokenEnv: String = "KWIKIBOT_OAUTH_ACCESS_TOKEN",
        val accessSecretEnv: String = "KWIKIBOT_OAUTH_ACCESS_SECRET",
        val username: String? = null,
        val optional: Boolean = false,
    ) {
        /** The four variables, in the order the consumer takes them. */
        val variables: List<String>
            get() = listOf(consumerKeyEnv, consumerSecretEnv, accessTokenEnv, accessSecretEnv)

        /** The consumer [environment] holds, or `null` when none of [variables] is set. */
        internal fun consumer(environment: (String) -> String?): Credentials.OAuth1? {
            val values = variables.map { name -> environment(name)?.takeIf { it.isNotBlank() } }
            if (values.all { it == null }) return null
            val [key, secret] = values.take(2)
            val [token, tokenSecret] = values.drop(2)
            check(key != null && secret != null && token != null && tokenSecret != null) {
                "${variables.joinToString()} are set only in part"
            }
            return Credentials.OAuth1(key, secret, token, tokenSecret, username)
        }
    }

    /**
     * How a run reads and writes. Anything left out keeps the run's own default.
     *
     * @param readConcurrency how many pages, or batches, a run works on at once.
     * @param writeConcurrency how many edits it has in flight at once.
     * @param readBatch how many pages it reads per request.
     * @param guards the checks each edit must pass before it is saved, as `--guard` names them: `"all"`, or
     *   some of `"shrink=0.3,blanking,categories,balance"`. A run given guards by its flags or its code keeps
     *   those.
     */
    @Serializable
    public data class RunSettings(
        val readConcurrency: Int? = null,
        val writeConcurrency: Int? = null,
        val readBatch: Int? = null,
        @IntroducedAt("1.6.0") val guards: String? = null,
    ) {
        init {
            guards?.let(EditGuards::parse)
        }
    }

    /**
     * How many requests the client has in flight, and how long a request may take.
     *
     * @param maxConcurrentRequests how many requests may be in flight at once, to every wiki together. Three
     *   by default, the most Wikimedia asks for; raise it only for a wiki whose operators allow more.
     * @param maxIdleConnections how many idle connections are kept for reuse.
     * @param timeout how long connecting, a request and a silent socket may each take: `60s`.
     */
    @Serializable
    public data class HttpSection(
        val maxConcurrentRequests: Int = HttpSettings.DEFAULT_CONCURRENT_REQUESTS,
        val maxIdleConnections: Int = HttpSettings.DEFAULT_CONNECTIONS,
        val timeout: String = "60s",
    ) {
        internal fun toSettings(): HttpSettings =
            HttpSettings(maxConcurrentRequests, maxIdleConnections, Duration.parse(timeout))
    }

    /**
     * How failed requests and lost sessions are retried. Anything left out keeps the client's default.
     *
     * @param maxRetries how many times a request may be retried before its failure is raised.
     * @param initialDelay the wait before the first retry: `1s`. It doubles each time.
     * @param maxDelay the longest any wait may be.
     * @param relogins how many times in ten minutes a lost session is logged back into; 0 for never.
     */
    @Serializable
    public data class RetrySettings(
        val maxRetries: Int? = null,
        val initialDelay: String? = null,
        val maxDelay: String? = null,
        val relogins: Int = WikiConfig.DEFAULT_RELOGINS,
    ) {
        internal fun toPolicy(): RetryPolicy {
            val defaults = RetryPolicy()
            return RetryPolicy(
                maxRetries = maxRetries ?: defaults.maxRetries,
                initialDelay = initialDelay?.let(Duration::parse) ?: defaults.initialDelay,
                maxDelay = maxDelay?.let(Duration::parse) ?: defaults.maxDelay,
            )
        }
    }

    /**
     * A named set of replacements, `[fixes.<name>]`, made in order: what `kwikibot run replace --fix <name>`
     * makes, and what a bot reads with [fix].
     *
     * ```toml
     * [fixes.typos]
     * summary = "Fixing typos"
     * regex = true
     * replacements = [
     *     ['\bteh\b', "the"],
     *     ['\brecieve(s|d)?\b', 'receive$1'],
     * ]
     * ```
     *
     * @param replacements each replacement as a pair: what to find, and what to put in its place.
     * @param regex whether what to find is a regular expression, whose replacement may name its groups as
     *   `$1`. Otherwise both are taken as written.
     * @param summary the edit summary, or `null` for the script to write one.
     * @throws IllegalArgumentException when there are no replacements, a replacement is not a pair or finds
     *   nothing, or, with [regex], what it finds is not a regular expression.
     */
    @Serializable
    public data class FixSet(
        val replacements: List<List<String>>,
        val regex: Boolean = false,
        val summary: String? = null,
    ) {
        init {
            require(replacements.isNotEmpty()) { "a fix needs at least one replacement" }
            for (replacement in replacements) {
                require(replacement.size == 2) {
                    "each replacement of a fix is a pair, what to find and what to put in its place; " +
                        "got ${replacement.size} values"
                }
                require(replacement[0].isNotEmpty()) { "a replacement of a fix has nothing to find" }
                require(!regex || runCatching { Regex(replacement[0]) }.isSuccess) {
                    "${replacement[0]} is not a regular expression"
                }
            }
        }

        /**
         * Each replacement as a pattern and the replacement to give `Regex.replace` or `Markup.replaceText`,
         * in order. Without [regex], both are escaped, so each is found and written as it is.
         */
        public fun patterns(): List<Pair<Regex, String>> = replacements.map { [from, to] ->
            if (regex) Regex(from) to to else Regex(Regex.escape(from)) to Regex.escapeReplacement(to)
        }
    }

    /**
     * What `kwikibot run <name>` gives a script before the arguments on its command line, `[scripts.<name>]`.
     * The command line comes after, so an option given there wins over the same option here.
     *
     * ```toml
     * [scripts.replace]
     * arguments = ["--fix", "typos", "--limit", "100"]
     * ```
     *
     * @param arguments the script's arguments and common flags, one an element.
     * @throws IllegalArgumentException when [arguments] holds `--save` or `--trial`: saving is asked for on
     *   the command line each time, never by a file.
     */
    @Serializable
    public data class ScriptDefaults(val arguments: List<String> = emptyList()) {
        init {
            val saving = arguments.map { it.substringBefore('=') }.firstOrNull { it in SAVING_FLAGS }
            require(saving == null) { "$saving is given on the command line, not in [scripts]" }
        }

        /**
         * Whether [arguments] name a file a run writes to: `--diff-log`, `--skip-log`, `--state` or
         * `--report`. A file found in the working directory may not, since anyone who could write there could
         * have named a file of the operator's.
         */
        public val writesFiles: Boolean
            get() = arguments.any { it.substringBefore('=') in WRITING_FLAGS }
    }

    /** Where read responses are remembered. Absent means they are not. */
    @Serializable
    public data class CacheSettings(
        /** Where on disk to keep them. */
        val path: String = "apicache",
        /** How long an entry stays usable, as a Kotlin duration: `12h`. */
        val ttl: String = "12h",
    ) {
        internal val timeToLive: Duration
            get() = Duration.parse(ttl)
    }

    /** Reading a configuration file, and the defaults it falls back to. */
    public companion object {
        /** What Wikimedia asks well-behaved bots to send. */
        public const val DEFAULT_MAXLAG: Int = 5

        /** The file name looked for in each of [searchPath]. */
        public const val FILE_NAME: String = "kwikibot.toml"

        private val strict = Toml(inputConfig = TomlInputConfig(ignoreUnknownNames = false))

        private val lenient = Toml(inputConfig = TomlInputConfig(ignoreUnknownNames = true))

        /**
         * How ktoml's message for an unknown key starts. ktoml keeps that exception internal, so it is
         * recognised by its message.
         */
        private const val UNKNOWN_KEY = "Unknown key received"

        /**
         * Reads a configuration from TOML text.
         *
         * An unknown key is logged as a warning and otherwise ignored.
         */
        public fun parse(text: String): BotConfig =
            try {
                strict.decodeFromString(serializer(), text)
            } catch (e: SerializationException) {
                val message = e.message.toString()
                if (!message.startsWith(UNKNOWN_KEY)) throw e
                log.warn { "kwikibot.toml: ${message.substringBefore(". Switch")}; ignored" }
                lenient.decodeFromString(serializer(), text)
            }

        /** Reads a configuration from a file. */
        public fun read(path: Path): BotConfig = parse(path.readText())

        /**
         * Finds and reads the configuration, or `null` if there is none.
         *
         * Searched in the order of [searchPath]: `KWIKIBOT_CONFIG` first, then the working directory, so a
         * bot in a checkout uses that checkout's configuration rather than whatever is in the home directory.
         *
         * A file found in the working directory was put there by whoever could write to it, not chosen by the
         * operator, so it may not send a login to a server of its own: one that names `wiki.server` and has a
         * `[login]`, `[oauth]` or `[oauth1]` section is refused. Pass it as [explicit], or set
         * `KWIKIBOT_CONFIG` to its absolute path, to use it anyway.
         *
         * @throws IllegalStateException if [explicit] does not exist, or the working directory's file names a
         *   server and a login.
         */
        public fun find(explicit: Path? = null): BotConfig? = find(explicit, searchPath())

        /**
         * [find] with [candidates] in place of [searchPath], and [workingDirectoryFile] as the file nobody
         * chose by naming it.
         */
        internal fun find(
            explicit: Path?,
            candidates: List<Path>,
            workingDirectoryFile: Path = Path(FILE_NAME),
        ): BotConfig? {
            explicit?.let {
                check(SystemFileSystem.exists(it)) { "no configuration at $it" }
                return read(it)
            }
            val path = candidates.firstOrNull { SystemFileSystem.exists(it) } ?: return null
            return read(path).also { if (path == workingDirectoryFile) it.checkFoundImplicitly() }
        }

        /**
         * Where a configuration is looked for, in order: `KWIKIBOT_CONFIG`, the working directory, the home
         * directory, the user configuration directory, and on Windows `%APPDATA%\kwikibot`.
         */
        public fun searchPath(): List<Path> = searchPath(::environmentVariable, homeDirectory())

        /** [searchPath] for a given environment and home directory. */
        internal fun searchPath(environment: (String) -> String?, home: String?): List<Path> =
            listOfNotNull(
                    environment("KWIKIBOT_CONFIG")?.let { Path(it) },
                    Path(FILE_NAME),
                    home?.let { Path(it, FILE_NAME) },
                    configHome(environment, home)?.let { Path(it, "kwikibot", FILE_NAME) },
                    environment("APPDATA")?.let { Path(it, "kwikibot", FILE_NAME) },
                )
                .distinct()

        /**
         * The directory user configuration lives in.
         *
         * `XDG_CONFIG_HOME` is the config home; `~/.config` is only its default for when the variable is
         * unset. Searching both would name the same file twice on any machine that sets the variable to that
         * default, which is what a Linux desktop does.
         */
        private fun configHome(environment: (String) -> String?, home: String?): Path? =
            when (val configured = environment("XDG_CONFIG_HOME")) {
                null -> home?.let { Path(it, ".config") }
                else -> Path(configured)
            }

        /**
         * A configuration file to start from.
         *
         * Written by `kwikibot init-config`. The login section names an environment variable rather than
         * holding a password.
         */
        public fun template(): String = TEMPLATE
    }
}

/** What [BotConfig.template] gives: a commented file to start from. */
private val TEMPLATE: String =
    """
    # kwikibot configuration. Passwords are never stored here: the login section names
    # an environment variable to read one from.

    [bot]
    name = "MyBot"
    version = "1.0"
    # Required by the Wikimedia user-agent policy: somewhere an operator can be reached.
    contact = "https://en.wiktionary.org/wiki/User:MyBot"

    [wiki]
    lang = "en"
    family = "wiktionary"
    # Or a wiki of your own:
    # server = "wiki.example.org"
    # scriptPath = "/w"

    [throttle]
    read = "100ms"
    write = "10s"

    # Create one at Special:BotPasswords, then:
    #     export KWIKIBOT_PASSWORD=...
    [login]
    account = "MyBot"
    botName = "mytask"
    passwordEnv = "KWIKIBOT_PASSWORD"
    # optional = true    # go on anonymously when the password is not set

    # Or an owner-only OAuth 2.0 consumer, which needs no login round trip:
    # [oauth]
    # tokenEnv = "KWIKIBOT_OAUTH_TOKEN"

    # Or an owner-only OAuth 1.0a consumer, which signs every request. Its four values are
    # read from KWIKIBOT_OAUTH_CONSUMER_KEY, _CONSUMER_SECRET, _ACCESS_TOKEN and _ACCESS_SECRET:
    # [oauth1]

    # How a run reads and writes.
    # [run]
    # readConcurrency = 4
    # writeConcurrency = 1
    # readBatch = 50

    # How many requests may be in flight at once; Wikimedia asks for 3 or fewer.
    # [http]
    # maxConcurrentRequests = 3
    # timeout = "60s"

    # [retry]
    # maxRetries = 5
    # relogins = 3

    # Replacements kwikibot run replace --fix typos makes, in order. With regex = true,
    # what to find is a regular expression and the replacement may name its groups as $1.
    # [fixes.typos]
    # summary = "Fixing typos"
    # replacements = [["teh", "the"], ["recieve", "receive"]]

    # Arguments kwikibot run replace gives the script before its command line's.
    # --save is never one of them.
    # [scripts.replace]
    # arguments = ["--fix", "typos", "--limit", "100"]

    # Remembers read responses, which is for developing a bot rather than running one.
    # [cache]
    # path = "apicache"
    # ttl = "12h"

    """
        .trimIndent()
