import com.fenakhay.kwikibot.bindings.client.allUsersWithDefaults
import com.fenakhay.kwikibot.bindings.client.blockWithDefaults
import com.fenakhay.kwikibot.bindings.client.blocksWithDefaults
import com.fenakhay.kwikibot.bindings.client.changeRightsWithDefaults
import com.fenakhay.kwikibot.bindings.client.contributionsWithDefaults
import com.fenakhay.kwikibot.bindings.client.emailWithDefaults
import com.fenakhay.kwikibot.bindings.client.resetPreferencesWithDefaults
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.PreferenceKind as ClientPreferenceKind
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/** The people editing a wiki, reached as `wiki.users`. */
@JsExport
public class UserService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /**
     * What the wiki knows about the accounts [names], by the name asked for. A name with no account behind it
     * comes back with `isMissing` set.
     */
    public fun info(names: Array<String>): Promise<Record<String, UserInfo>> = scope.promise {
        wiki.users.info(names.toList()).toRecord(::UserInfo)
    }

    /** The account this session is logged in as, with the rights the session has. */
    public fun current(): Promise<UserInfo> = scope.promise { UserInfo(wiki.users.current()) }

    /** The edits [user], an account or address, has made, newest first. */
    public fun contributions(
        user: String,
        options: ContributionsOptions? = null,
    ): AsyncIterable<Contribution> = listing {
        wiki.contributionsWithDefaults(
            user,
            options?.namespaces?.asList(),
            options?.start?.let(::instantOf),
            options?.end?.let(::instantOf),
            options?.show?.map { it.unsafeCast<String>() },
            options?.tag,
            options?.limit,
        )
    }
        .toAsyncIterable(scope) { Contribution(it, wiki.namespaces) }

    /**
     * Blocks [user], an account or address, with [reason], which they will see. Needs the `block` right.
     * Rejects with what the wiki said when it refuses.
     */
    public fun block(user: String, reason: String, options: BlockOptions? = null): Promise<Unit> =
        scope.promiseVoid {
            wiki.blockWithDefaults(
                user,
                reason,
                options?.expiry?.let(::instantOf),
                options?.anonymousOnly,
                options?.preventAccountCreation,
                options?.autoBlock,
            )
        }

    /** Lifts the block on [user]. Needs the `block` right. */
    public fun unblock(user: String, reason: String = ""): Promise<Unit> = scope.promiseVoid {
        wiki.users.unblock(user, reason)
    }

    /** The blocks in force, newest first. */
    public fun blocks(options: BlocksOptions? = null): AsyncIterable<BlockRecord> = listing {
        wiki.blocksWithDefaults(
            options?.users?.asList(),
            options?.show?.map { it.unsafeCast<String>() },
            options?.start?.let(::instantOf),
            options?.end?.let(::instantOf),
            options?.limit,
        )
    }
        .toAsyncIterable(scope, ::BlockRecord)

    /** Every account on the wiki, in name order. */
    public fun allUsers(options: AllUsersOptions? = null): AsyncIterable<UserInfo> = listing {
        wiki.allUsersWithDefaults(
            options?.from,
            options?.to,
            options?.prefix,
            options?.group?.asList(),
            options?.withEditsOnly,
            options?.excludeTemporary,
            options?.limit,
        )
    }
        .toAsyncIterable(scope, ::UserInfo)

    /**
     * Adds [user] to groups, takes them from others, or both. Needs the `userrights` right.
     *
     * Rejects when nothing is added or taken away, or when one group is both.
     */
    public fun changeRights(user: String, options: ChangeRightsOptions? = null): Promise<Unit> =
        scope.promiseVoid {
            wiki.changeRightsWithDefaults(
                user,
                options?.add?.asList(),
                options?.remove?.asList(),
                options?.reason,
                options?.expiry,
            )
        }

    /**
     * This account's preferences, by name, every value as text: a box as `"1"` or `"0"`. Read anew each time,
     * so a read after `setPreferences` sees what it saved.
     */
    public fun preferences(): Promise<Record<String, String>> = scope.promise {
        wiki.users.preferences().toRecord { it }
    }

    /**
     * Changes this account's preferences, each by name, `null` putting one back to the wiki's default. Needs
     * the `editmyoptions` right. A value may hold `|`. Resolves to the ones the wiki refused, by name, with
     * what it said about each, and saves the rest; empty when it took them all. Rejects a name that is empty
     * or holds `=`.
     */
    public fun setPreferences(changes: Record<String, String?>): Promise<Record<String, String>> =
        scope.promise {
            wiki.users.setPreferences(changes.toMap()).toRecord { it }
        }

    /**
     * Puts this account's preferences back to the wiki's defaults: those of [kinds], from `"registered"`,
     * `"registered-multiselect"`, `"registered-checkmatrix"`, `"userjs"`, `"special"` and `"unused"`, or
     * every kind unless given.
     */
    public fun resetPreferences(kinds: Array<PreferenceKind>? = null): Promise<Unit> = scope.promiseVoid {
        wiki.resetPreferencesWithDefaults(
            kinds?.map { enumArgument<ClientPreferenceKind>("kinds", it.unsafeCast<String>()) }
        )
    }

    /**
     * Emails [target] through the wiki, from this account, with [subject] and the plain text [text].
     *
     * This sends a real email to a real person, and it cannot be taken back. Wikis rate-limit it, MediaWiki's
     * default being twenty a day, and it is paced as a write. Resolves to `"sent"`, or to why the account
     * cannot be emailed: `"no-such-user"`, `"no-address"` or `"not-accepted"`. Rejects when this account may
     * not send email, has no confirmed address, or has reached the limit.
     */
    public fun email(
        target: String,
        subject: String,
        text: String,
        options: EmailOptions? = null,
    ): Promise<EmailResult> = scope.promise {
        EmailResult(wiki.emailWithDefaults(target, subject, text, options?.ccMe))
    }
}
