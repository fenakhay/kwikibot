import com.fenakhay.kwikibot.bindings.testing.fakeWikiIdOf
import com.fenakhay.kwikibot.bindings.testing.refusalNamed
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.protocol.ApiFailure
import com.fenakhay.kwikibot.testkit.FakePageService as ClientFakePageService
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A wiki's pages held in memory, for testing a bot with no wiki. Give it to `createFakeWiki`. Edits are
 * applied to the text it holds and recorded, so a test can check both what the bot decided and what the page
 * ended up saying. A stale `baseRevision` is a conflict, `createOnly` on a page that exists and `noCreate` on
 * one that does not are refused. It does not edit numbered sections, and an edit of one rejects saying so.
 */
@JsExport
public class FakePageService(options: FakePageServiceOptions? = null) {
    internal val service: ClientFakePageService =
        ClientFakePageService(
            options?.pages?.toMap().orEmpty(),
            fakeWikiIdOf(options?.wiki),
            { ref -> fromJs { options?.refuse?.invoke(nameOf(ref)) }?.let { refusalOf(ref, it) } },
            options?.failWith?.let { fail -> { wikiErrorOf(fromJs { fail() }) } },
            { text, ref -> fromJs { options?.expand?.invoke(text, ref?.let(::nameOf)) } ?: text },
        )

    /** The current text of the page [title], or `null` if it does not exist. */
    public fun text(title: String): String? = service.text(title)

    /** The revision the page [title] is at, or `null` if it does not exist. */
    public fun revision(title: String): Double? = service.revision(title)?.value?.toDouble()

    /** Whether the page [title] is on the fake watchlist. */
    public fun isWatched(title: String): Boolean = service.isWatched(title)

    /** Every edit that was applied, in order. Each read gives those so far, and does not change after. */
    public val edits: Array<FakeEdit>
        get() = service.edits.map { [ref, edit] -> FakeEdit(ref, edit) }.toTypedArray()
}

private fun wikiErrorOf(failure: FakeFailure) =
    requireNotNull(
            ApiFailure.from(
                buildJsonObject {
                    put(
                        "error",
                        buildJsonObject {
                            put("code", failure.code)
                            put("info", failure.info.orEmpty())
                        },
                    )
                }
            )
        )
        .toWikiError()

private fun refusalOf(ref: PageRef, refusal: FakeRefusal): EditOutcome.Refused =
    refusalNamed(
        ref,
        refusal.status.unsafeCast<String>(),
        refusal.detail,
        refusal.currentRevision?.let { RevisionId(it.toLong()) },
        refusal.protectionLevel,
        refusal.isCascadingProtection,
        refusal.retryAfter?.milliseconds,
        refusal.filter,
        refusal.captchaId,
        refusal.wasDeleted,
        refusal.code,
    )
