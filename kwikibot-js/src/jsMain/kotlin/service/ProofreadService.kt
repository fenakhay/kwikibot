import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.ProofreadQuality as ClientProofreadQuality
import com.fenakhay.kwikibot.client.service.ProofreadText as ClientProofreadText
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/**
 * Wikisource's scanned pages, reached as `wiki.proofread`. Every method rejects without the ProofreadPage
 * extension rather than answering with nothing.
 */
@JsExport
public class ProofreadService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /** The proofreading quality of each of [titles] that has one. */
    public fun quality(titles: Array<String>): Promise<Array<PageQuality>> = scope.promise {
        wiki.proofread
            .quality(titles.map { wiki.ref(it) })
            .map { [ref, quality] -> PageQuality(wiki.titleOf(ref), quality) }
            .toTypedArray()
    }

    /** The index the scanned page [title] belongs to, which is the book it is part of, or `null`. */
    public fun indexOf(title: String): Promise<String?> = scope.promise {
        wiki.proofread.indexOf(wiki.ref(title))?.let(wiki::titleOf)
    }

    /** The titles of the scanned pages of [index], in page order. */
    public fun pagesOf(index: String): Promise<Array<String>> = scope.promise {
        wiki.proofread.pagesOf(wiki.ref(index)).map(wiki::titleOf).toTypedArray()
    }
}

/**
 * The quality named by the [level] ProofreadPage stores, as `PageQuality` spells it, or `null` when no
 * quality has that number.
 */
@JsExport
public fun proofreadQualityOf(level: Int): ProofreadQuality? =
    ClientProofreadQuality.of(level)?.argumentName()?.unsafeCast<ProofreadQuality>()

/**
 * Reads the wikitext of a `Page:` page. A page not in the usual shape comes back as all body, and writing
 * that back gives the page as it was.
 */
@JsExport
public fun parseProofreadText(wikitext: String): ProofreadText {
    val parsed = ClientProofreadText.parse(wikitext)
    return ProofreadText(
        parsed.header,
        parsed.body,
        parsed.footer,
        parsed.quality?.argumentName()?.unsafeCast<ProofreadQuality>(),
        parsed.proofreader,
    )
}
