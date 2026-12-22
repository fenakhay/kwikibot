package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The wikis a fleet edits through, one session per account and wiki.
 *
 * A session is opened the first time it is asked for and kept afterwards, so bots on one account share one
 * login and one budget: each account has its own client and its own throttle, made from the pace in [config],
 * so bots on one account hold each other back and bots on different accounts do not. A second login over a
 * bot password session is not a fresh start but an error, which is why sharing is not only an economy.
 * Opening is also where a wrong password shows up, so a bad account fails the bot pointed at it, not the
 * fleet, and a slow login holds back only the bots on that account.
 *
 * [credentials] is asked for each wiki an account opens, so an account may log in differently on different
 * wikis, or be refused on a wiki that is not its own. A client carries one login and sends it only to the
 * wikis it was given for: wikis an account opens with the same credentials share one client, and wikis it
 * opens with different ones never do, so one wiki's password or token never reaches another. An account whose
 * credentials change is told to [forget] what it has open.
 *
 * @param config the transport settings every account shares.
 * @param credentials the login of an account by name on the wiki at an endpoint; `null` is the default
 *   account. It answers `null` to refuse that account on that wiki, and then nothing is sent there and the
 *   bot asking fails; [Credentials.Anonymous] opens the wiki without logging in.
 * @param clients how to make a client, which a test replaces.
 */
@OptIn(ExperimentalAtomicApi::class)
public class Accounts(
    private val config: WikiConfig,
    private val credentials: (account: String?, endpoint: ApiEndpoint) -> Credentials?,
    private val clients: (WikiConfig, Credentials) -> WikiClient = ::realClient,
) : AutoCloseable {

    /**
     * Accounts whose login is the same on every wiki.
     *
     * @param config the transport settings every account shares.
     * @param credentials the credentials of an account by name; `null` is the default account. Reads the
     *   environment by default, under `KWIKIBOT_` and, through [namedCredentials], `KWIKIBOT_<NAME>_`.
     * @param clients how to make a client, which a test replaces.
     */
    public constructor(
        config: WikiConfig,
        credentials: (String?) -> Credentials = credentialsIn(::environmentVariable),
        clients: (WikiConfig, Credentials) -> WikiClient = ::realClient,
    ) : this(config, { account, _ -> credentials(account) }, clients)

    /**
     * What is open for one account: its wikis, and a client for each login it has used. All of it is under
     * [lock].
     */
    private class Session {
        val lock = Mutex()
        val wikis = mutableMapOf<ApiEndpoint, Wiki>()
        val clients = mutableMapOf<Credentials, WikiClient>()
    }

    private val sessions = AtomicReference<Map<String?, Session>>(emptyMap())

    /** Every client made, forgotten or not, for [close]. */
    private val made = AtomicReference<List<WikiClient>>(emptyList())

    /**
     * The wiki at [endpoint], as [account], logging in if this is the first time it is wanted.
     *
     * @param endpoint which wiki.
     * @param account which account, or `null` for the default one.
     * @throws IllegalStateException if [credentials] refuses [account] on [endpoint].
     */
    public suspend fun wiki(endpoint: ApiEndpoint, account: String? = null): Wiki {
        val session = sessionOf(account)
        return session.lock.withLock {
            session.wikis[endpoint] ?: open(session, endpoint, account).also { session.wikis[endpoint] = it }
        }
    }

    /** Opens [endpoint] on the client of the login [credentials] gives [account] there, made if it is new. */
    private suspend fun open(session: Session, endpoint: ApiEndpoint, account: String?): Wiki {
        val login =
            checkNotNull(credentials(account, endpoint)) {
                val who = if (account == null) "the default account" else "the account '$account'"
                "$who may not be used on ${endpoint.server}"
            }
        return session.clients.getOrPut(login) { newClient(login) }.wiki(endpoint)
    }

    private fun newClient(login: Credentials): WikiClient {
        val paced = Throttle(config.throttle.read, config.throttle.write)
        val client = clients(config.copy(throttle = paced), login)
        val _ = made.updateThenFetch { it + client }
        return client
    }

    /**
     * Drops what is open for [account], so the next wiki it is asked for logs in afresh with whatever
     * [credentials] gives then, as after its password changed.
     *
     * A run already going keeps the wiki it has, on the old login, until it ends; the clients behind it are
     * closed with these accounts.
     *
     * @param account which account, or `null` for the default one.
     * @return whether anything was open for it.
     */
    public suspend fun forget(account: String?): Boolean {
        val session = sessionOf(account)
        return session.lock.withLock {
            val open = session.clients.isNotEmpty()
            session.wikis.clear()
            session.clients.clear()
            open
        }
    }

    /**
     * The session of [account]. Names that differ only in case read the same variables, so they are one
     * account and share one session rather than logging in twice.
     */
    private fun sessionOf(account: String?): Session {
        val key = account?.uppercase()
        return sessions
            .updateThenFetch { known -> if (key in known) known else known + (key to Session()) }
            .getValue(key)
    }

    /** Closes every client, those an account was made to [forget] too. */
    override fun close() {
        val _ = sessions.exchange(emptyMap())
        made.exchange(emptyList()).forEach { it.close() }
    }

    /** Where credentials are read from. */
    public companion object {
        /**
         * The credentials of the account called [account], from [environment] under `KWIKIBOT_<ACCOUNT>_`: an
         * OAuth 2.0 token in `OAUTH_TOKEN`; an OAuth 1.0a consumer in `OAUTH_CONSUMER_KEY`,
         * `OAUTH_CONSUMER_SECRET`, `OAUTH_ACCESS_TOKEN` and `OAUTH_ACCESS_SECRET`; or a bot password in
         * `ACCOUNT`, `BOT_NAME` and `PASSWORD`, as [Credentials.fromEnvironment] reads them.
         *
         * An account that is named has to be there. Going on as somebody else or as nobody would put its
         * edits under the wrong name.
         *
         * @throws IllegalStateException naming the variables, if they are not set or are set only in part, or
         *   if both kinds of OAuth are set.
         */
        public fun namedCredentials(
            account: String,
            environment: (String) -> String? = ::environmentVariable,
        ): Credentials {
            val prefix = "KWIKIBOT_${account.uppercase()}"
            val credentials = Credentials.fromEnvironment(prefix, environment)
            check(credentials != Credentials.Anonymous) {
                "the account '$account' has no credentials: set ${prefix}_OAUTH_TOKEN, or " +
                    "${prefix}_OAUTH_CONSUMER_KEY, ${prefix}_OAUTH_CONSUMER_SECRET, " +
                    "${prefix}_OAUTH_ACCESS_TOKEN and ${prefix}_OAUTH_ACCESS_SECRET, or " +
                    "${prefix}_ACCOUNT, ${prefix}_BOT_NAME and ${prefix}_PASSWORD"
            }
            return credentials
        }

        /**
         * The credentials of an account by name from [environment]: the default account's under `KWIKIBOT_`,
         * and a named one's as [namedCredentials] reads them.
         */
        internal fun credentialsIn(environment: (String) -> String?): (String?) -> Credentials = { account ->
            if (account == null) Credentials.fromEnvironment("KWIKIBOT", environment)
            else namedCredentials(account, environment)
        }
    }
}

@NotCoverable("makes a client that logs in to a real wiki, which no test does")
private fun realClient(config: WikiConfig, login: Credentials): WikiClient = WikiClient(config, login)
