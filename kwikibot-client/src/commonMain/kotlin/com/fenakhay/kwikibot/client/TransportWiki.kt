package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.client.internal.ApiWiki
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.SiteInfo
import io.ktor.client.HttpClient

/**
 * A wiki whose services send every request through [transport], as a wiki a [WikiClient] opens does, but
 * which asks nothing on its own: [info] and [identity] are what it would have read on opening. It is how a
 * test answers with a `MockTransport`, or how a program that already holds a transport and the site's details
 * reaches the services without logging in again.
 *
 * Files are uploaded and downloaded over HTTP rather than through the transport, so without [http] and
 * [userAgent] the wiki's file listings work and an upload or download fails saying why.
 */
public fun Wiki(
    transport: MediaWikiTransport,
    info: SiteInfo,
    identity: Identity,
    http: HttpClient? = null,
    userAgent: UserAgent? = null,
): Wiki = ApiWiki(info, identity, transport, TokenStore(transport), http, transport.endpoint, userAgent)
