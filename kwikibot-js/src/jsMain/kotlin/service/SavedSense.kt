import com.fenakhay.kwikibot.wikibase.SavedSense as ClientSavedSense

/** A lexeme's sense as a write saved it, with the revision the write made. */
@JsExport
public class SavedSense internal constructor(private val saved: ClientSavedSense) {

    /** The sense as the repository has it now, its id included. */
    public val sense: LexemeSense
        get() = LexemeSense(saved.sense)

    /** The lexeme's revision after the write, for the next write's `baseRevision`. */
    public val revision: Double
        get() = saved.revision.toDouble()
}
