import com.fenakhay.kwikibot.wikibase.EntityMatch as ClientEntityMatch

/** One hit from an entity search: enough to choose between candidates. */
@JsExport
public class EntityMatch internal constructor(private val match: ClientEntityMatch) {

    /** The entity found. */
    public val id: String
        get() = match.id.value

    /** Its label in the language searched, or `null`. */
    public val label: String?
        get() = match.label

    /** Its description, which is what usually separates two candidates, or `null`. */
    public val description: String?
        get() = match.description
}
