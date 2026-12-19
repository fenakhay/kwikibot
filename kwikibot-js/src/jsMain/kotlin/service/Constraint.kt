import com.fenakhay.kwikibot.wikibase.Constraint as ClientConstraint

/** A constraint, as a property's `property constraint` statement defines it. */
@JsExport
public class Constraint internal constructor(private val constraint: ClientConstraint) {

    /** The id of the statement on the property that defines it, such as `"P31$…"`. */
    public val id: String
        get() = constraint.id

    /** The item for its type, such as `"Q21503250"` for a type constraint. */
    public val type: String
        get() = constraint.type.value

    /** The type's label in the wiki's language, or `null`. */
    public val typeLabel: String?
        get() = constraint.typeLabel

    /** Where it is defined, as the repository writes the link, often without a scheme, or `null`. */
    public val link: String?
        get() = constraint.link
}
