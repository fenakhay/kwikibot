/** A page on a wiki that an item is about. */
@JsExport
public class EntitySiteLink(
    /** The wiki's database name, such as `"enwiktionary"`. */
    public val site: String,
    /** The page's title on that wiki. */
    public val title: String,
    /** Marks on the link, each an item id, such as the badge for a featured article. */
    public val badges: Array<String> = emptyArray(),
)
