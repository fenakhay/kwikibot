package com.fenakhay.kwikibot.net.transport

import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.http.Cookie
import io.ktor.http.Url

/**
 * A cookie jar that keeps a cookie only when the host that set it may set it, as RFC 6265 says.
 *
 * Ktor's own jar keeps a cookie for whatever `Domain` it names, so any host a client reaches, a tool or a
 * redirect, could set a session cookie for the wiki's domain and have the bot carry it into its next edit.
 * Here a `Domain` must be the host itself or a domain the host is in, and must have a dot in it, so a cookie
 * for a whole top-level domain is refused too.
 *
 * @param jar where the cookies it keeps are kept.
 */
public class HostBoundCookies(private val jar: CookiesStorage = AcceptAllCookiesStorage()) : CookiesStorage {

    public override suspend fun get(requestUrl: Url): List<Cookie> = jar.get(requestUrl)

    public override suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
        if (mayBeSetBy(requestUrl.host.lowercase(), cookie.domain)) jar.addCookie(requestUrl, cookie)
    }

    public override fun close() {
        jar.close()
    }

    private fun mayBeSetBy(host: String, domain: String?): Boolean {
        val named = domain?.trim()?.trimStart('.')?.lowercase()?.ifEmpty { null } ?: return true
        if (named == host) return true
        return '.' in named && host.endsWith(".$named")
    }
}
