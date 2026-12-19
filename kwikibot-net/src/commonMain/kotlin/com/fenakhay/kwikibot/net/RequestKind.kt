package com.fenakhay.kwikibot.net

/** Whether a request only reads, or changes the wiki. Writes are paced far more slowly. */
public enum class RequestKind {
    /** Reads nothing but the wiki's own state, and is paced in tens of milliseconds. */
    READ,

    /** Changes the wiki, and is paced in seconds. */
    WRITE,
}
