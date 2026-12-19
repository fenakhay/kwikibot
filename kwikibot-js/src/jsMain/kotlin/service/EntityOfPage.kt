/** One entity found for a page, with the title it was asked for. */
@JsExport
public class EntityOfPage
internal constructor(
    /** The title as it was asked for. */
    public val title: String,
    /** The entity about it. */
    public val entity: Entity,
)
