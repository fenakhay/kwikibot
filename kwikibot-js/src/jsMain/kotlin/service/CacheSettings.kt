/** Where read responses are remembered. */
@JsExport
public class CacheSettings(
    /** Where on disk to keep them; `"apicache"` unless given. */
    public val path: String = "apicache",
    /** How long an entry stays usable, as a Kotlin duration; `"12h"` unless given. */
    public val ttl: String = "12h",
)
