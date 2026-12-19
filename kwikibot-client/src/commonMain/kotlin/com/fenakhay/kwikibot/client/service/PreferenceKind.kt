package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** A kind of preference, as [UserService.resetPreferences] resets them. */
@MediaWikiParameter("options", "resetkinds")
public enum class PreferenceKind(internal val apiValue: String) {
    /** A preference the wiki's preferences page shows and validates. */
    REGISTERED("registered"),

    /** One box of a preference that is a set of boxes, such as which namespaces to search. */
    REGISTERED_MULTISELECT("registered-multiselect"),

    /** One cell of a preference that is a grid of boxes, such as which notifications go where. */
    REGISTERED_CHECKMATRIX("registered-checkmatrix"),

    /** A value a user script keeps, named `userjs-` and something. */
    USERJS("userjs"),

    /**
     * A preference the wiki keeps but only its own pages set, such as the date of the last password change.
     */
    SPECIAL("special"),

    /** A value nothing on the wiki reads any longer. */
    UNUSED("unused"),
}
