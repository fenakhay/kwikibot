package com.fenakhay.kwikibot.net.transport

/**
 * A write held back before it was sent, by [BeforeWrite] or because [ReadOnlyWikis] says its wiki may only be
 * read: the wiki never heard of [request].
 */
public class WriteWithheld internal constructor(public val request: ApiRequest, why: String) :
    IllegalStateException("action=${request.action} $why") {

    /** A write [BeforeWrite] held back. */
    public constructor(request: ApiRequest) : this(request, "was held back before it was sent")
}
