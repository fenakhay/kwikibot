import com.fenakhay.kwikibot.bindings.fleet.fleetWithDefaults
import com.fenakhay.kwikibot.client.WikiClient as ClientWikiClient
import com.fenakhay.kwikibot.fleet.Accounts as ClientAccounts
import com.fenakhay.kwikibot.fleet.Question as ClientQuestion
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable
import io.ktor.client.engine.HttpClientEngine
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.io.files.Path

internal fun questionOf(question: ClientQuestion): Question {
    val plain: dynamic = js("({})")
    plain.title = question.title
    plain.summary = question.summary
    plain.diff = question.diff
    plain.runId = question.runId?.toDouble()
    return plain.unsafeCast<Question>()
}

/**
 * Makes the wikis a fleet edits through.
 *
 * A login goes only to the wikis it was given for: wikis an account opens with different logins never share a
 * session.
 *
 * @param contact a URL or email address the wiki's operators can reach you at.
 * @param options the transport settings every account shares. Its `login` is the default account, and its
 *   `scriptPath` and `secure` are ignored, since each wiki comes with an `Endpoint`.
 * @param credentials gives an account's login by name, or `null` for the default account, on the wiki at an
 *   `Endpoint`, and `null` for an anonymous session. Unless given, in Node, an account not otherwise known is
 *   read from the environment, under `KWIKIBOT_` and `KWIKIBOT_<NAME>_`.
 * @param allowed whether an account, or `null` for the default one, may open the wiki at an `Endpoint`. Any
 *   answer but `true` refuses it: nothing is sent there, and the wiki it was asked for is rejected. Every
 *   account may open every wiki unless given.
 */
@JsExport
public fun createAccounts(
    contact: String,
    options: ConnectOptions? = null,
    credentials: ((account: String?, endpoint: Endpoint) -> BotPassword?)? = null,
    allowed: ((account: String?, endpoint: Endpoint) -> Boolean)? = null,
): Accounts = createAccounts(contact, options, credentials, allowed, engine = null)

/** [createAccounts], through [engine], or the platform's own when it is `null`. */
internal fun createAccounts(
    contact: String,
    options: ConnectOptions?,
    credentials: ((account: String?, endpoint: Endpoint) -> BotPassword?)?,
    allowed: ((account: String?, endpoint: Endpoint) -> Boolean)?,
    engine: HttpClientEngine?,
): Accounts {
    withoutLoggingBanner()
    return Accounts(
        ClientAccounts(
            configOf(contact, options),
            credentials = { account, endpoint ->
                val wiki = Endpoint(endpoint)
                val answer: Any? = if (allowed == null) true else fromJs { allowed(account, wiki) }
                if (answer != true) null else loginFor(account, wiki, options, credentials)
            },
            clients = { config, login -> ClientWikiClient(config, login, engine = engine) },
        )
    )
}

/** The login of [account] on [wiki]: [options]'s for the default account, else what [credentials] gives. */
private fun loginFor(
    account: String?,
    wiki: Endpoint,
    options: ConnectOptions?,
    credentials: ((account: String?, endpoint: Endpoint) -> BotPassword?)?,
): Credentials {
    val login = if (account == null) options?.login else null
    return login?.credentials
        ?: if (credentials != null) {
            fromJs { credentials(account, wiki) }?.credentials ?: Credentials.Anonymous
        } else if (account == null) {
            hideFields(Credentials.fromEnvironment("KWIKIBOT", ::environmentVariable))
        } else {
            hideFields(ClientAccounts.namedCredentials(account, ::environmentVariable))
        }
}

/**
 * Opens a fleet of [bots], with everything a fleet can be told. Unlike `createFleet`, it shares [options]'s
 * `accounts` with whatever else uses them.
 */
@JsExport
public fun createFleetWith(options: FleetHostOptions, bots: Array<BotSpec>): Fleet {
    withoutLoggingBanner()
    if (options.directory != null) requireFileSystem("a directory for runs")
    val scope = CoroutineScope(SupervisorJob())
    val fleet =
        fleetWithDefaults(
            bots.map(::SpecBot),
            options.accounts.accounts,
            options.endpoint.endpoint,
            scope,
            questions = { bot, question ->
                val ask = options.onQuestion
                ask != null && settledCall { ask(bot, questionOf(question)) } == true
            },
            out = lineObserver(options.onLine),
            stop = options.stop?.policy,
            directory = options.directory?.let(::Path),
            clock = options.now?.let(::clockOf),
            heartbeat = options.heartbeat?.milliseconds,
        )
    return Fleet(fleet, null, scope)
}
