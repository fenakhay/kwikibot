import com.fenakhay.kwikibot.model.Signatures
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title as ParsedTitle

/**
 * Reads [text] as a page title the way MediaWiki does, with the namespaces every MediaWiki has, under their
 * English names. `Wiki.parseTitle` reads one with a wiki's own namespaces.
 */
@JsExport public fun parseTitle(text: String): Title = Title(ParsedTitle.parse(text), NamespaceMap.CANONICAL)

/**
 * The times of the signatures in [text], in the order they appear, read with the formats of [language] in
 * UTC. `Wiki.signatureTimes` reads them in a wiki's own time zone and with its own month names.
 */
@JsExport
public fun signatureTimes(text: String, language: String = "en"): Array<SignatureTime> =
    Signatures.forLanguage(language).findAll(text).map(::SignatureTime).toTypedArray()
