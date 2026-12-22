import com.fenakhay.kwikibot.fleet.Accounts as ClientAccounts
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.promise

/**
 * The wikis a fleet edits through, one session per account and wiki, so bots on one account share one login
 * and one budget. A wrong password shows up when a session opens, so it fails the bot pointed at it, not the
 * fleet. Close it when done.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public class Accounts internal constructor(internal val accounts: ClientAccounts) {

    /**
     * The wiki at [endpoint], as [account], or the default one, logging in if this is the first time it is
     * wanted. Closing the accounts closes it.
     */
    public fun wiki(endpoint: Endpoint, account: String? = null): Promise<Wiki> = GlobalScope.promise {
        Wiki(accounts.wiki(endpoint.endpoint, account), CoroutineScope(SupervisorJob())) {}
    }

    /**
     * Drops what is open for [account], or the default one, so the next wiki it is asked for logs in afresh
     * with whatever `credentials` gives then, as after its password changed. A run already going keeps its
     * session until the accounts close. Resolves to whether anything was open.
     */
    public fun forget(account: String? = null): Promise<Boolean> = GlobalScope.promise {
        accounts.forget(account)
    }

    /** Closes every session. */
    public fun close() {
        accounts.close()
    }
}
