package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * One purge a [FakePageService] was asked for, as [FakePageService.purges] lists them.
 *
 * @property refs the pages it was asked to purge, in the order given.
 * @property forceLinkUpdate whether their links tables were to be rendered again.
 */
public data class FakePurge(val refs: List<PageRef>, val forceLinkUpdate: Boolean)
