package com.fenakhay.kwikibot.model

/** Which way a language is written. */
public enum class TextDirection {
    /** Written left to right, which most languages are. */
    LEFT_TO_RIGHT,

    /** Written right to left: Arabic, Hebrew, Persian. */
    RIGHT_TO_LEFT;

    /** Reading the direction a wiki reports. */
    public companion object {
        /** Reads the `dir` a wiki reports, defaulting to left-to-right when it says nothing. */
        public fun of(value: String?): TextDirection =
            if (value.equals("rtl", ignoreCase = true)) RIGHT_TO_LEFT else LEFT_TO_RIGHT
    }
}
