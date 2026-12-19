import com.fenakhay.kwikibot.wikibase.SavedForm as ClientSavedForm

/** A lexeme's form as a write saved it, with the revision the write made. */
@JsExport
public class SavedForm internal constructor(private val saved: ClientSavedForm) {

    /** The form as the repository has it now, its id included. */
    public val form: LexemeForm
        get() = LexemeForm(saved.form)

    /** The lexeme's revision after the write, for the next write's `baseRevision`. */
    public val revision: Double
        get() = saved.revision.toDouble()
}
