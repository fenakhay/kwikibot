/** How fast requests may go out, in milliseconds between the starts of two. */
@JsExport
public external interface ThrottleOptions {
    /** The least time between two reads; 100 unless given. */
    public val read: Double?

    /** The least time between two writes; 10000 unless given. */
    public val write: Double?
}
