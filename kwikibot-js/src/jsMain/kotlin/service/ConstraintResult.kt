import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.wikibase.ConstraintResult as ClientConstraintResult

/** What a check of one constraint on one snak of a statement found. */
@JsExport
public class ConstraintResult internal constructor(private val result: ClientConstraintResult) {

    /** The statement checked, by its id. */
    public val statementId: String
        get() = result.statementId

    /** The statement's own property. */
    public val property: String
        get() = result.property.value

    /** Where on the statement the snak checked is: `"main"`, `"qualifier"` or `"reference"`. */
    public val place: ConstraintPlace
        get() = result.place.argumentName().unsafeCast<ConstraintPlace>()

    /** The property of the snak checked, whose constraint this is: `property` itself for the main snak. */
    public val snakProperty: String
        get() = result.snakProperty.value

    /** What the check found, `"unknown"` for a status this package does not know. */
    public val status: ConstraintStatus
        get() = result.status.argumentName().unsafeCast<ConstraintStatus>()

    /** The constraint checked. */
    public val constraint: Constraint
        get() = Constraint(result.constraint)

    /** What is wrong, as plain text, or `null` when there is nothing to say. */
    public val message: String?
        get() = result.message
}
