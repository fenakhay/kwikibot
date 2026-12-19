import com.fenakhay.kwikibot.wikibase.entity.Entity as ParsedEntity

/** One inflected form of a lexeme. */
@JsExport
public class LexemeForm internal constructor(private val form: ParsedEntity.Form) {

    /** The form's id, such as `"L1-F2"`. */
    public val id: String
        get() = form.id.value

    /** How the form is spelled, by language. */
    public val representations: Record<String, LanguageValue>
        get() = form.representations.toRecord(::languageValueOf)

    /** What makes it this form, each an item id: plural, genitive, past participle. */
    public val grammaticalFeatures: Array<String>
        get() = form.grammaticalFeatures.map { it.value }.toTypedArray()

    /** Statements about the form itself rather than about the word, by property. */
    public val statements: Record<String, Array<Claim>>
        get() = claimsByProperty(form.statements)
}
