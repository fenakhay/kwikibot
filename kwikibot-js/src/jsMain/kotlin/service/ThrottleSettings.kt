/** How fast requests may go out. */
@JsExport
public class ThrottleSettings(
    /** Between reads, as a Kotlin duration such as `"100ms"`, which is the default. */
    public val read: String = "100ms",
    /** Between writes, `"10s"` unless given, the conventional bot pace on Wikimedia wikis. */
    public val write: String = "10s",
)
