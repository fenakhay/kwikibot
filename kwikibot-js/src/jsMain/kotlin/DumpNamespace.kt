import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.model.DumpNamespace as ClientDumpNamespace

/** One namespace as a dump's siteinfo lists it. */
@JsExport
public class DumpNamespace internal constructor(private val namespace: ClientDumpNamespace) {

    /** The namespace's number. */
    public val key: Int
        get() = namespace.key

    /** How titles in it are cased, if the dump names a known rule. */
    public val case: TitleCase?
        get() = namespace.case?.argumentName()?.unsafeCast<TitleCase>()

    /** Its name in the wiki's language, empty for the main namespace. */
    public val name: String
        get() = namespace.name
}
