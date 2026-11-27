package com.fenakhay.kwikibot.net.transport

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpRedirect
import kotlinx.io.IOException

/**
 * A client on fetch that follows redirects itself rather than letting fetch follow them. Followed by fetch, a
 * redirect is out of Ktor's sight: a POST and its body go on to wherever it points, plain HTTP included, and
 * a login meant for one wiki rides along. Followed by Ktor, each hop is checked as on the other platforms,
 * and a login goes only to the wikis it belongs to. Node shows Ktor the redirect; a browser hides it, so
 * there a redirect fails instead of being followed.
 */
internal actual fun defaultClient(
    settings: HttpSettings,
    configure: HttpClientConfig<*>.() -> Unit,
): HttpClient =
    HttpClient(Js) {
        followRedirects = false
        install(HttpRedirect)
        configure()
    }

/**
 * fetch rejects a request it cannot send, which the Js engine passes on as an `Error`; its timeouts are an
 * `IOException`.
 */
internal actual fun isConnectionFailure(failure: Throwable): Boolean =
    failure is IOException || failure is Error
