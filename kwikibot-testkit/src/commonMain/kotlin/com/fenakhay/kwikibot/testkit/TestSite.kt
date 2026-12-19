package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.InterwikiMap
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.protocol.SiteInfo

/** The wiki a test wiki says it is: an English test wiki called [id], parsing titles against [namespaces]. */
internal fun testSiteInfo(id: WikiId, namespaces: NamespaceMap): SiteInfo =
    SiteInfo(
        id = id,
        siteName = "Test Wiki",
        language = LangCode("en"),
        server = "test.example.org",
        articlePath = "/wiki/$1",
        mainPage = "Main Page",
        generator = "MediaWiki 1.47.0",
        namespaces = namespaces,
        interwiki = InterwikiMap.EMPTY,
    )

/** Who a test wiki says is logged in. Any non-zero id: zero is how the model says "anonymous". */
internal val TEST_BOT: Identity = Identity(name = "TestBot", id = 1, groups = setOf("bot"))
