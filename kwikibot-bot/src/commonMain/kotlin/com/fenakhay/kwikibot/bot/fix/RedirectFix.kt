package com.fenakhay.kwikibot.bot.fix

import com.fenakhay.kwikibot.model.title.Title

/** What [RedirectFixer.examine] decides for one redirect. */
public sealed interface RedirectFix {

    /**
     * Point the redirect at [target] by saving [text].
     *
     * @property target an existing page that is not a redirect, with the section to point at, if any.
     * @property text the redirect's text, pointing at [target].
     * @property bypassed the redirect it pointed at, when it was a double redirect.
     * @property movedFrom the missing page whose move led to [target], when it was a broken redirect.
     */
    public data class Retarget(
        val target: Title.Local,
        val text: String,
        val bypassed: Title.Local?,
        val movedFrom: Title.Local?,
    ) : RedirectFix

    /** The redirect leads to [missing], which does not exist and was not moved: it is for deletion. */
    public data class Broken(val missing: Title.Local) : RedirectFix

    /** Nothing is to be done with the redirect, for [reason]. */
    public data class Leave(val reason: String) : RedirectFix
}
