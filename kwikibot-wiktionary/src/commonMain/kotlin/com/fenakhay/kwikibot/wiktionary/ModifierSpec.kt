package com.fenakhay.kwikibot.wiktionary

/**
 * The inline modifiers a parameter takes, for checking a value against: a template's own choice, which a
 * caller gives, built from the groups `Module:parameter utilities` defines.
 *
 * ```
 * val spec = ModifierSpec.LINK + ModifierSpec.Q + ModifierSpec.L
 * InlineModifiers.parse("chat<t:cat><tt:x>").check(spec)  // Unrecognized prefix 'tt', should be one of …
 * ```
 *
 * @property allowed the prefixes it takes with a value.
 * @property repeatable those of [allowed] that may be given more than once.
 * @property flags the prefixes it takes without a value, as `{{desc}}` takes `<inh>`.
 * @property aliases prefixes that are another prefix under a second name, as `gloss` is `t`: given both, a
 *   term gives that prefix twice.
 */
public data class ModifierSpec(
    val allowed: Set<String>,
    val repeatable: Set<String> = emptySet(),
    val flags: Set<String> = emptySet(),
    val aliases: Map<String, String> = emptyMap(),
) {
    /** This spec and [other] together. */
    public operator fun plus(other: ModifierSpec): ModifierSpec =
        ModifierSpec(
            allowed + other.allowed,
            repeatable + other.repeatable,
            flags + other.flags,
            aliases + other.aliases,
        )

    /** This spec with only [prefixes], as a group added with `include` in `Module:parameter utilities`. */
    public fun include(vararg prefixes: String): ModifierSpec = keep { it in prefixes }

    /** This spec without [prefixes], as a group added with `exclude`. */
    public fun exclude(vararg prefixes: String): ModifierSpec = keep { it !in prefixes }

    /** This spec taking [prefixes] with no value too. */
    public fun withFlags(vararg prefixes: String): ModifierSpec = copy(flags = flags + prefixes)

    private fun keep(wanted: (String) -> Boolean): ModifierSpec =
        ModifierSpec(
            allowed.filter(wanted).toSet(),
            repeatable.filter(wanted).toSet(),
            flags.filter(wanted).toSet(),
            aliases.filterKeys(wanted),
        )

    /** The groups of `Module:parameter utilities`. */
    public companion object {
        /**
         * What `{{l}}` takes: `alt`, `t` (and `gloss`), `tr`, `ts`, `g`, `pos`, `ng`, `lit`, `id` and `sc`.
         */
        public val LINK: ModifierSpec =
            ModifierSpec(
                setOf("alt", "t", "gloss", "tr", "ts", "g", "pos", "ng", "lit", "id", "sc"),
                aliases = mapOf("gloss" to "t"),
            )

        /** Left and right qualifiers, `q` and `qq`. */
        public val Q: ModifierSpec = ModifierSpec(setOf("q", "qq"))

        /** Left and right accent qualifiers, `a` and `aa`. */
        public val A: ModifierSpec = ModifierSpec(setOf("a", "aa"))

        /** Left and right labels, `l` and `ll`. */
        public val L: ModifierSpec = ModifierSpec(setOf("l", "ll"))

        /** References, `ref`, which may be given more than once. */
        public val REF: ModifierSpec = ModifierSpec(setOf("ref"), repeatable = setOf("ref"))

        /** A term's own language, `lang`. */
        public val LANG: ModifierSpec = ModifierSpec(setOf("lang"))

        /** Form-of tags, `infl`. */
        public val INFL: ModifierSpec = ModifierSpec(setOf("infl"))
    }
}

/**
 * How this term breaks Wiktionary's rules for writing modifiers, and [spec]'s: its [ModifiedTerm.problems],
 * then a prefix [spec] does not take, a flag it does not take, and a prefix given twice that it does not
 * repeat.
 */
public fun ModifiedTerm.check(spec: ModifierSpec): List<InlineProblem> {
    val found = problems.toMutableList()
    val seen = mutableSetOf<String>()
    for (modifier in modifiers) {
        val prefix = modifier.prefix
        val known = if (modifier.isFlag) prefix in spec.flags else prefix in spec.allowed
        when {
            !known && modifier.isFlag ->
                found +=
                    InlineProblem(
                        "Modifier ${modifier.serialize()} lacks a prefix, should begin with one of " +
                            listed(spec.allowed.map { "'$it:'" }),
                        modifier.range,
                        Severity.ERROR,
                    )
            !known ->
                found +=
                    InlineProblem(
                        "Unrecognized prefix '$prefix', should be one of " +
                            listed(spec.allowed.map { "'$it'" }),
                        modifier.range,
                        Severity.ERROR,
                    )
            !seen.add(spec.aliases[prefix] ?: prefix) && prefix !in spec.repeatable ->
                found += InlineProblem("Prefix '$prefix' occurs twice", modifier.range, Severity.ERROR)
        }
    }
    return found
}

/** How this value breaks Wiktionary's rules and [spec]'s, between its terms and in each of them. */
public fun ModifiedValue.check(spec: ModifierSpec): List<InlineProblem> =
    valueProblems + items.flatMap { it.check(spec) }

private fun listed(items: List<String>): String {
    val sorted = items.sorted()
    return if (sorted.size <= 1) sorted.joinToString()
    else sorted.dropLast(1).joinToString(", ") + " and " + sorted.last()
}
