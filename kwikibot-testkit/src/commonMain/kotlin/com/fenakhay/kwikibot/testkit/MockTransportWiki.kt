package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.auth.Identity

/**
 * A wiki whose real services answer through this transport: what a test uses for a service the fakes do not
 * model, alone or handed to a [FakeWiki] beside fake pages. It is the wiki [FakeWiki] says it is, logged in
 * as [identity], and asks nothing on opening. Files cannot be uploaded or downloaded through it.
 *
 * ```
 * val transport = MockTransport { MockTransport.json("""{"query":{"logevents":[]}}""") }
 * val wiki = FakeWiki(FakePageService(), logs = transport.wiki().logs)
 * ```
 */
public fun MockTransport.wiki(
    id: WikiId = WikiId("testwiki"),
    namespaces: NamespaceMap = NamespaceMap.CANONICAL,
    identity: Identity = TEST_BOT,
): Wiki = Wiki(this, testSiteInfo(id, namespaces), identity)
