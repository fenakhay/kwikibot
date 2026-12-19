package com.fenakhay.kwikibot.client.model

/** How readers reached the pages counted. */
public enum class PageviewAccess(internal val segment: String) {
    /** Every way at once: the desktop site, the mobile site and the apps. */
    ALL_ACCESS("all-access"),

    /** The desktop site. */
    DESKTOP("desktop"),

    /** The Wikipedia apps. */
    MOBILE_APP("mobile-app"),

    /** The mobile site. */
    MOBILE_WEB("mobile-web"),
}
