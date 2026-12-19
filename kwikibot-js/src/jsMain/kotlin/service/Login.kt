import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.net.Kwikibot
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import io.github.oshai.kotlinlogging.Level

/**
 * The login the environment holds under [prefix]: an `OAuth2` from `<prefix>_OAUTH_TOKEN`, or a `BotPassword`
 * from `<prefix>_ACCOUNT`, `<prefix>_BOT_NAME` and `<prefix>_PASSWORD`. `null` when neither is set, which a
 * bot that must log in can check for, and always in a browser, which has no environment.
 *
 * [environment] reads a variable, the process environment unless given. Throws when a bot password is set
 * only in part, which is a mistake rather than a choice to run anonymously.
 *
 * An `OAuth1` is read from `<prefix>_OAUTH_CONSUMER_KEY`, `<prefix>_OAUTH_CONSUMER_SECRET`,
 * `<prefix>_OAUTH_ACCESS_TOKEN` and `<prefix>_OAUTH_ACCESS_SECRET`, with `<prefix>_ACCOUNT` as its username,
 * and wins over a bot password as an `OAuth2` does. Those four set only in part throw, as does any of them
 * set beside `<prefix>_OAUTH_TOKEN`; the message names the variables, never what they hold.
 */
@JsExport
public fun credentialsFromEnvironment(
    prefix: String = "KWIKIBOT",
    environment: ((name: String) -> String?)? = null,
): BotPassword? =
    loginOf(
        Credentials.fromEnvironment(prefix) { name ->
            fromJs { (environment ?: ::environmentVariable)(name) }
        }
    )

/** [found] as what this package logs in with, or `null` for an anonymous session. */
internal fun loginOf(found: Credentials): BotPassword? =
    when (found) {
        is Credentials.Anonymous -> null
        is Credentials.BotPassword -> BotPassword(found.account, found.botName, found.password)
        is Credentials.OAuth2 -> OAuth2(found.accessToken, found.username)
        is Credentials.OAuth1 ->
            OAuth1(
                found.consumerKey,
                found.consumerSecret,
                found.accessToken,
                found.accessSecret,
                found.username,
            )
    }

/** The name this library goes by in a user agent. */
@JsExport public const val LIBRARY_NAME: String = Kwikibot.NAME

/** Where to read about this library, for a user agent that has nothing better to point at. */
@JsExport public const val LIBRARY_URL: String = Kwikibot.URL

/** This library's version. */
@JsExport public fun libraryVersion(): String = Kwikibot.version

/** What this runs on, such as Node's version, as a bug report says it. */
@JsExport public fun libraryRuntime(): String = Kwikibot.runtime

/** The operating system this runs on, as a bug report says it. */
@JsExport public fun libraryPlatform(): String = Kwikibot.platform

/**
 * The runtime and operating system this runs on, and the library's version, one line each, for a bug report.
 */
@JsExport public fun versionReport(): String = Kwikibot.report()

/**
 * How much the library says on the console: `"trace"`, `"debug"`, `"info"`, `"warn"`, `"error"` or `"off"`.
 * `"info"` until set, and it holds for every wiki in the process.
 */
@JsExport
public fun setLogLevel(level: LogLevel) {
    KotlinLoggingConfiguration.direct.logLevel = enumArgument<Level>("level", level.unsafeCast<String>())
}

/** How much the library says on the console, as `setLogLevel` spells it. */
@JsExport
public fun logLevel(): LogLevel =
    KotlinLoggingConfiguration.direct.logLevel.argumentName().unsafeCast<LogLevel>()
