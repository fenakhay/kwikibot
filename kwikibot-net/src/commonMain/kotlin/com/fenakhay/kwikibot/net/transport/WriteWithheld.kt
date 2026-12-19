package com.fenakhay.kwikibot.net.transport

/** A write that [BeforeWrite] held back: the wiki never heard of [request]. */
public class WriteWithheld(public val request: ApiRequest) :
    IllegalStateException("action=${request.action} was held back before it was sent")
