package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * Unsaved templates and modules to parse with, through the TemplateSandbox extension Wikimedia's wikis run.
 *
 * @param prefixes pages under which sandboxed versions live. With `User:Me/sandbox`, a transclusion of
 *   `Template:Foo` uses `User:Me/sandbox/Template:Foo` where that page exists.
 * @param title one page to stand in for with [text], such as `Module:foo`, for this parse only.
 * @param text what [title] says for this parse.
 * @param contentModel the content model of [text], `Scribunto` for a module. The wiki goes by the title when
 *   it is absent.
 */
public data class TemplateSandbox(
    val prefixes: List<String> = emptyList(),
    val title: PageRef? = null,
    val text: String? = null,
    val contentModel: String? = null,
) {
    init {
        require((title == null) == (text == null)) {
            "a page to stand in for needs its text, and text needs a page"
        }
        require(prefixes.isNotEmpty() || title != null) {
            "a sandbox needs prefixes or a page to stand in for"
        }
    }
}
