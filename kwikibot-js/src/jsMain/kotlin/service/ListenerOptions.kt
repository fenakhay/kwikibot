/**
 * Hears what a client does on a bot's behalf. Every function is optional. One that throws fails the request.
 * What it is given never holds a password, a token or an auth header: the value of any parameter or field
 * named so is `"[redacted]"` instead, whatever was sent.
 */
@JsExport
public external interface ListenerOptions {
    /** Hears each answer the wiki sent, with the request's parameters. Not one served from a cache. */
    public val onResponse: ((params: Record<String, String>, response: Record<String, JsonValue>) -> Unit)?

    /** Hears each retry: its parameters, which retry it is, the wait in milliseconds, and why. */
    public val onRetry:
        ((params: Record<String, String>, attempt: Int, wait: Double, reason: String) -> Unit)?

    /** Hears a wiki asking the whole client to hold back, for this many milliseconds. */
    public val onPenalty: ((wait: Double) -> Unit)?

    /** Hears a dropped session being restored by logging in again. */
    public val onRelogin: ((identity: Identity) -> Unit)?
}
