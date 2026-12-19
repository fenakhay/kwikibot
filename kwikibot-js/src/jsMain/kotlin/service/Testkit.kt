import com.fenakhay.kwikibot.bindings.testing.DEFAULT_FAKE_IDENTITY
import com.fenakhay.kwikibot.bindings.testing.fakeIdentityOf
import com.fenakhay.kwikibot.bindings.testing.fakeWikiIdOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.auth.Identity as ClientIdentity
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.testkit.FakePageService as ClientFakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki as ClientFakeWiki
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/** The revision every page of a `FakePageService` is at before anything edits it. */
@JsExport public const val FAKE_INITIAL_REVISION: Double = 1.0

/**
 * A wiki that exists only in memory, for testing a bot with no wiki: the facade `Wiki`, so `wiki.botRun`,
 * `wiki.page`, `wiki.pagesService` and the rest work on it. Pages are real. Anything not handed in is not
 * implemented, and rejects saying so, since a fake that answered with an empty list would make a test pass
 * while the bot did nothing: `files`, `extensions` and `proofread` always, and those of
 * [FakeWikiOptions.services] unless given. A listing rejects as it is walked; what answers at once, such as
 * `extensions.has`, throws.
 */
@JsExport
public fun createFakeWiki(options: FakeWikiOptions? = null): Wiki {
    withoutLoggingBanner()
    val from: ClientWiki? = options?.services?.wiki
    val identity = options?.identity
    val fake =
        ClientFakeWiki(
            options?.pages?.service ?: ClientFakePageService(),
            fakeWikiIdOf(options?.id),
            options?.namespaces?.namespaces ?: NamespaceMap.CANONICAL,
            if (identity == null) DEFAULT_FAKE_IDENTITY else identityOf(identity),
            from?.lists,
            from?.revisions,
            from?.users,
            from?.logs,
            from?.renderer,
            from?.meta,
            options?.transport?.transport as MediaWikiTransport?,
        )
    return Wiki(fake, CoroutineScope(SupervisorJob())) {}
}

private fun identityOf(identity: FakeIdentity): ClientIdentity =
    fakeIdentityOf(identity.name, identity.id?.toLong(), identity.groups?.asList(), identity.rights?.asList())

internal fun nameOf(ref: PageRef): String = NamespaceMap.CANONICAL.format(ref.title)
