import com.fenakhay.kwikibot.client.model.Coordinate as ClientCoordinate

/** The coordinates of one page. */
@JsExport
public class PageCoordinates
internal constructor(
    /** The page. */
    public val title: String,
    private val found: List<ClientCoordinate>,
) {
    /** Its coordinates. */
    public val coordinates: Array<Coordinate>
        get() = found.map(::Coordinate).toTypedArray()
}
