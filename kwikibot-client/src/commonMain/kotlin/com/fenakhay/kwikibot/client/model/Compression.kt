package com.fenakhay.kwikibot.client.model

/** How a dump is compressed. */
public enum class Compression {
    /** Plain XML. */
    NONE,

    /** gzip. */
    GZIP,

    /** bzip2, which is what Wikimedia publishes, including multistream dumps. */
    BZIP2,
}
