import com.fenakhay.kwikibot.client.model.SiteMatrix as ClientSiteMatrix
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.page.WikiId

/** Every Wikimedia wiki, from `wiki.siteMatrix()`. */
@JsExport
public class SiteMatrix internal constructor(private val matrix: ClientSiteMatrix) {

    /** Every wiki the matrix lists, in its order. */
    public val wikis: Array<MatrixWiki>
        get() = matrix.wikis.map(::MatrixWiki).toTypedArray()

    /** The wikis of one [project], such as `"wiktionary"`. */
    public fun of(project: String): Array<MatrixWiki> = matrix.of(project).map(::MatrixWiki).toTypedArray()

    /** The wiki of [project] in [language], or `null` when there is none. */
    public fun get(language: String, project: String): MatrixWiki? =
        matrix[LangCode(language), project]?.let(::MatrixWiki)

    /** The wiki with the database name [id], or `null`. */
    public fun byId(id: String): MatrixWiki? = matrix[WikiId(id)]?.let(::MatrixWiki)

    /** The wikis a bot can actually edit: not closed, not private. */
    public fun open(): Array<MatrixWiki> = matrix.open().map(::MatrixWiki).toTypedArray()

    /** The language codes [project] exists in. */
    public fun languagesOf(project: String): Array<String> =
        matrix.languagesOf(project).map { it.code }.toTypedArray()
}

/** Reads a recorded `action=sitematrix` response. */
@JsExport
public fun decodeSiteMatrix(response: Record<String, JsonValue>): SiteMatrix =
    SiteMatrix(ClientSiteMatrix.decode(jsonObjectOf(response)))
