package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.TransportListener

/**
 * Stops `kwikibot shell` changing the wiki unasked: every request that would, which is every one that sends a
 * token or is paced as a write, is refused before it is sent unless [saving], and then sent only once [ask]
 * says yes to what it would do. Logging in and out are let through.
 *
 * @param ask asks whether to send the request it describes.
 */
internal class WriteGuard(private val ask: (String) -> Boolean) : TransportListener {

    /**
     * Whether the shell was started with `--save`. Until it is set, nothing is sent that changes the wiki.
     */
    @Volatile var saving: Boolean = false

    override fun onSend(request: ApiRequest) {
        if (!writes(request)) return
        check(saving) { "this shell is read-only; start it with --save to change the wiki" }
        check(ask(describe(request))) { "not sent" }
    }

    private fun writes(request: ApiRequest): Boolean =
        request.action !in LETTHROUGH && (request.kind == RequestKind.WRITE || "token" in request.params)

    /** What [request] would do, in a line or a few, with the wiki's own text made safe to show. */
    private fun describe(request: ApiRequest): String = buildString {
        append("This line wants to ").append(request.action)
        for (name in SHOWN) {
            val value = request.params[name] ?: continue
            append("\n  ").append(name).append(": ").append(displayable(value.take(SHOWN_LENGTH)))
            if (value.length > SHOWN_LENGTH) append("…")
        }
        for (name in COUNTED) {
            request.params[name]?.let {
                append("\n  ").append(name).append(": ").append(it.length).append(" characters")
            }
        }
    }

    private companion object {
        val LETTHROUGH = setOf("login", "clientlogin", "logout")
        val SHOWN = listOf("title", "from", "to", "summary", "reason", "section")
        val COUNTED = listOf("text", "appendtext", "prependtext")
        const val SHOWN_LENGTH = 200
    }
}
