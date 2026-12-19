import com.fenakhay.kwikibot.client.model.Coordinate as ClientCoordinate

/** A point on the globe, as GeoData records it for a page. */
@JsExport
public class Coordinate internal constructor(private val coordinate: ClientCoordinate) {

    /** Degrees north, negative for south. */
    public val latitude: Double
        get() = coordinate.latitude

    /** Degrees east, negative for west. */
    public val longitude: Double
        get() = coordinate.longitude

    /** Which globe, `"earth"` unless the wiki says otherwise. */
    public val globe: String
        get() = coordinate.globe

    /** Whether this is the page's main coordinate rather than one of several it mentions. */
    public val isPrimary: Boolean
        get() = coordinate.isPrimary

    /** What is at the point, such as `"city"` or `"mountain"`, or `null`. */
    public val type: String?
        get() = coordinate.type
}
