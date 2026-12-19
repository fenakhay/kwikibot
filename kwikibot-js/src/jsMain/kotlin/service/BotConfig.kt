import com.fenakhay.kwikibot.bot.BotConfig as ClientBotConfig
import com.fenakhay.kwikibot.net.cache.ResponseCache as ClientResponseCache
import kotlin.js.Promise
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.promise
import kotlinx.io.files.Path

/**
 * A bot's configuration, as a TOML file says it, with no credential in it: the file names an environment
 * variable to read each from, so it can be committed. `parseBotConfig` and `findBotConfig` read one, and
 * `createBotConfig` makes one.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public class BotConfig internal constructor(internal val config: ClientBotConfig) {

    /** How the bot identifies itself. */
    public val bot: BotIdentity
        get() = config.bot.let { BotIdentity(it.name, it.contact, it.version) }

    /** Which wiki to work on unless a command says otherwise. */
    public val wiki: WikiSelection
        get() = config.wiki.let { WikiSelection(it.lang, it.family, it.server, it.scriptPath) }

    /** How fast requests may go out. */
    public val throttle: ThrottleSettings
        get() = ThrottleSettings(config.throttle.read, config.throttle.write)

    /** A bot-password login, or `null`. */
    public val login: LoginSettings?
        get() = config.login?.let { LoginSettings(it.account, it.botName, it.passwordEnv, it.optional) }

    /** Where read responses are remembered, or `null` when they are not. */
    public val cache: CacheSettings?
        get() = config.cache?.let { CacheSettings(it.path, it.ttl) }

    /** The replication lag in seconds above which a wiki should defer requests; 0 sends no `maxlag`. */
    public val maxlag: Int
        get() = config.maxlag

    /** An OAuth 2.0 login, or `null`. Used in place of [login] when both are given and its token is set. */
    public val oauth: OAuthSettings?
        get() = config.oauth?.let { OAuthSettings(it.tokenEnv, it.username, it.optional) }

    /**
     * An OAuth 1.0a login, or `null`. Used in place of [login] when both are given and its variables are set;
     * refused beside an [oauth] whose token is set.
     */
    public val oauth1: OAuth1Settings?
        get() =
            config.oauth1?.let {
                OAuth1Settings(
                    it.consumerKeyEnv,
                    it.consumerSecretEnv,
                    it.accessTokenEnv,
                    it.accessSecretEnv,
                    it.username,
                    it.optional,
                )
            }

    /** How a bot run reads and writes. */
    public val run: RunSettings
        get() = config.run.let { RunSettings(it.readConcurrency, it.writeConcurrency, it.readBatch) }

    /** How many connections the client keeps to the wiki, and how long a request may take. */
    public val http: HttpSection
        get() = config.http.let { HttpSection(it.maxConcurrentRequests, it.maxIdleConnections, it.timeout) }

    /** How failed requests and lost sessions are retried. */
    public val retry: RetrySettings
        get() = config.retry.let { RetrySettings(it.maxRetries, it.initialDelay, it.maxDelay, it.relogins) }

    /**
     * What to open a client with, as this configuration describes it, for `createClient` and `connectWith`.
     * The login is left to [credentials]. With a `[cache]`, it needs a filesystem, which a browser does not
     * have.
     */
    public fun connectOptions(): ConnectOptions {
        val built = config.toWikiConfig()
        val options: dynamic = js("({})")
        options.userAgent = UserAgent(built.userAgent.tool, built.userAgent.version, built.userAgent.contact)

        val throttle: dynamic = js("({})")
        throttle.read = milliseconds(built.throttle.read)
        throttle.write = milliseconds(built.throttle.write)
        options.throttle = throttle

        val retry: dynamic = js("({})")
        retry.maxRetries = built.retry.maxRetries
        retry.initialDelay = milliseconds(built.retry.initialDelay)
        retry.maxDelay = milliseconds(built.retry.maxDelay)
        options.retry = retry

        options.maxlag = built.maxlag
        options.relogins = built.relogins

        val http: dynamic = js("({})")
        http.maxConcurrentRequests = built.http.maxConcurrentRequests
        http.maxIdleConnections = built.http.maxIdleConnections
        http.timeout = milliseconds(built.http.timeout)
        options.http = http

        config.cache?.let { settings ->
            requireFileSystem("a configuration with a [cache]")
            options.cache = DiskCache(settings.path, milliseconds(Duration.parse(settings.ttl)))
        }
        check(config.cache != null || built.cache === ClientResponseCache.NONE)
        return options.unsafeCast<ConnectOptions>()
    }

    /**
     * The login this configuration describes, or `null` for none: an `OAuth2` when its token is set, else a
     * `BotPassword`.
     *
     * With [oauth1] configured, an `OAuth1` when its four variables are set.
     *
     * @param environment reads a variable, the process environment unless given.
     * @throws IllegalStateException when a login is configured and its variable is not set, and the login is
     *   not marked `optional`.
     */
    public fun credentials(environment: ((name: String) -> String?)? = null): BotPassword? =
        loginOf(if (environment == null) config.credentials() else config.credentials(environment))

    /** The family named in the file, or a failure when the file names no family there is. */
    public fun family(): Family = Family(config.family())

    /** The language code named in the file. */
    public fun language(): String = config.language().code

    /** Where the wiki's API is. */
    public fun endpoint(): Endpoint = Endpoint(config.endpoint())

    /**
     * Opens the wiki the file names on [client], which [connectOptions] and [credentials] make the one the
     * file describes. Closing it leaves the client open.
     */
    public fun connect(client: WikiClient): Promise<Wiki> = GlobalScope.promise {
        Wiki(config.connect(client.client), CoroutineScope(SupervisorJob())) {}
    }

    private fun milliseconds(duration: Duration): Double = duration.inWholeMilliseconds.toDouble()
}

/** Makes a configuration from [init]. */
@JsExport
@Suppress("CyclomaticComplexMethod")
public fun createBotConfig(init: BotConfigInit): BotConfig {
    val defaults =
        ClientBotConfig(ClientBotConfig.BotIdentity(init.bot.name, init.bot.version, init.bot.contact))
    return BotConfig(
        defaults.copy(
            wiki =
                init.wiki?.let {
                    ClientBotConfig.WikiSelection(it.lang, it.family, it.server, it.scriptPath)
                } ?: defaults.wiki,
            throttle =
                init.throttle?.let { ClientBotConfig.ThrottleSettings(it.read, it.write) }
                    ?: defaults.throttle,
            login =
                init.login?.let {
                    ClientBotConfig.LoginSettings(it.account, it.botName, it.passwordEnv, it.optional)
                },
            cache = init.cache?.let { ClientBotConfig.CacheSettings(it.path, it.ttl) },
            maxlag = init.maxlag ?: defaults.maxlag,
            oauth = init.oauth?.let { ClientBotConfig.OAuthSettings(it.tokenEnv, it.username, it.optional) },
            run =
                init.run?.let {
                    ClientBotConfig.RunSettings(it.readConcurrency, it.writeConcurrency, it.readBatch)
                } ?: defaults.run,
            http =
                init.http?.let {
                    ClientBotConfig.HttpSection(it.maxConcurrentRequests, it.maxIdleConnections, it.timeout)
                } ?: defaults.http,
            retry =
                init.retry?.let {
                    ClientBotConfig.RetrySettings(it.maxRetries, it.initialDelay, it.maxDelay, it.relogins)
                } ?: defaults.retry,
            oauth1 =
                init.oauth1?.let {
                    ClientBotConfig.OAuth1Settings(
                        it.consumerKeyEnv,
                        it.consumerSecretEnv,
                        it.accessTokenEnv,
                        it.accessSecretEnv,
                        it.username,
                        it.optional,
                    )
                },
        )
    )
}

/** The file name a configuration is looked for under. */
@JsExport public const val BOT_CONFIG_FILE_NAME: String = ClientBotConfig.FILE_NAME

/** The `maxlag` Wikimedia asks well-behaved bots to send. */
@JsExport public const val BOT_CONFIG_DEFAULT_MAXLAG: Int = ClientBotConfig.DEFAULT_MAXLAG

/**
 * Reads a configuration from TOML [text]. An unknown key is logged as a warning and otherwise ignored, so a
 * file written for a newer version still runs.
 */
@JsExport public fun parseBotConfig(text: String): BotConfig = BotConfig(ClientBotConfig.parse(text))

/** Reads a configuration from the file at [path]. Node only. */
@JsExport
public fun readBotConfig(path: String): BotConfig {
    requireFileSystem("reading a configuration")
    return BotConfig(ClientBotConfig.read(Path(path)))
}

/**
 * Reads the configuration at [explicit], throwing when it cannot, or when none is given finds it along
 * `botConfigSearchPath`, or `null` if there is none. Node only.
 *
 * A file found in the working directory that names `wiki.server` and a login is refused, since whoever could
 * write to that directory chose where the login goes: pass it as [explicit] to use it anyway.
 */
@JsExport
public fun findBotConfig(explicit: String? = null): BotConfig? {
    requireFileSystem("finding a configuration")
    return ClientBotConfig.find(explicit?.let(::Path))?.let(::BotConfig)
}

/**
 * Where a configuration is looked for, in order: `KWIKIBOT_CONFIG`, the working directory, the home
 * directory, the user configuration directory, and on Windows `%APPDATA%\kwikibot`.
 */
@JsExport
public fun botConfigSearchPath(): Array<String> =
    ClientBotConfig.searchPath().map { it.toString() }.toTypedArray()

/** A configuration file to start from, whose login section names an environment variable. */
@JsExport public fun botConfigTemplate(): String = ClientBotConfig.template()
