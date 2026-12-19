import com.fenakhay.kwikibot.model.page.CategoryInfo as ClientCategoryInfo

/** How much one category holds, as the wiki counts it. */
@JsExport
public class CategoryInfo
internal constructor(
    /** The category, prefix included. */
    public val title: String,
    private val info: ClientCategoryInfo,
) {
    /** Everything in it: pages, files and subcategories together. */
    public val size: Int
        get() = info.size

    /** Ordinary pages. */
    public val pages: Int
        get() = info.pages

    /** Files. */
    public val files: Int
        get() = info.files

    /** Subcategories. */
    public val subcategories: Int
        get() = info.subcategories

    /** Whether it is hidden from the box at the foot of its members. */
    public val hidden: Boolean
        get() = info.hidden
}
