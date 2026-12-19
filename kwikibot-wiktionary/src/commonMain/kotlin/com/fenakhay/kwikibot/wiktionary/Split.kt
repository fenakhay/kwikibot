package com.fenakhay.kwikibot.wiktionary

/**
 * How a value holding several terms is cut into them, as a template that takes a list in one parameter cuts
 * it.
 */
public sealed class Split {
    internal abstract fun length(units: List<ScanUnit>, at: Int): Int

    internal abstract val written: String

    /**
     * Wiktionary's comma, as `Module:parse utilities` splits on it: a comma followed by whitespace is part of
     * a term (`Strasbourg, France`), and so is one written `\,`.
     */
    public data object Comma : Split() {
        override val written: String = ","

        override fun length(units: List<ScanUnit>, at: Int): Int {
            if (units[at].char != ',') return 0
            val before = units.getOrNull(at - 1)
            val after = units.getOrNull(at + 1)
            val escaped = before?.char == '\\'
            val spaced = after?.char?.isWhitespace() == true
            return if (escaped || spaced) 0 else 1
        }
    }

    /** Every occurrence of [delimiter], such as `//` or a space, in the value's text. */
    public data class On(val delimiter: String) : Split() {
        init {
            require(delimiter.isNotEmpty()) { "a delimiter cannot be empty" }
        }

        override val written: String
            get() = delimiter

        override fun length(units: List<ScanUnit>, at: Int): Int =
            if (delimiter.indices.all { units.getOrNull(at + it)?.char == delimiter[it] }) delimiter.length
            else 0
    }

    /** The ways to split. */
    public companion object {
        /** [Comma]. */
        public val COMMA: Split
            get() = Comma

        /** Splitting on every [delimiter]. */
        public fun on(delimiter: String): Split = On(delimiter)
    }
}
