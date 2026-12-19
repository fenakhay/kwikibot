import com.fenakhay.kwikibot.wikibase.entity.Entity as ParsedEntity

/** One sense of a lexeme. */
@JsExport
public class LexemeSense internal constructor(private val sense: ParsedEntity.Sense) {

    /** The sense's id, such as `"L1-S1"`. */
    public val id: String
        get() = sense.id.value

    /** What the sense means, by language. */
    public val glosses: Record<String, LanguageValue>
        get() = sense.glosses.toRecord(::languageValueOf)

    /** Statements about this meaning rather than about the word, by property. */
    public val statements: Record<String, Array<Claim>>
        get() = claimsByProperty(sense.statements)
}
