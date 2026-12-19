import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Reference as ParsedReference

/** A source cited for a statement. */
@JsExport
public class Reference(
    /** The snaks that make up the citation, such as a URL and a retrieval date. */
    public val snaks: Array<Snak>
) {
    internal val reference: ParsedReference = ParsedReference(snaks.map { it.snak })

    /** The snaks for [property] in this reference. */
    public fun get(property: String): Array<Snak> = reference[EntityId(property)].map(::Snak).toTypedArray()
}
