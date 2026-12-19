import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.fix.Fix as ClientFix
import com.fenakhay.kwikibot.bot.fix.Fixes
import com.fenakhay.kwikibot.bot.fix.Messages as ClientMessages
import com.fenakhay.kwikibot.bot.fix.Replacement as ClientReplacement

/** How many unchanged lines `unifiedDiff` shows around each change unless told. */
@JsExport public const val DIFF_DEFAULT_CONTEXT: Int = Diffs.DEFAULT_CONTEXT

/**
 * A unified diff of one page edit, for review before anything is saved, or `""` when nothing changes.
 *
 * @param before the text as it stands.
 * @param after the text as it would be.
 * @param title the page, for the header.
 * @param context how many unchanged lines to show around each change.
 */
@JsExport
public fun unifiedDiff(
    before: String,
    after: String,
    title: String,
    context: Int = Diffs.DEFAULT_CONTEXT,
): String = Diffs.unified(before, after, title, context)

/**
 * Makes a fix.
 *
 * @param name how the fix is named on a command line.
 * @param description what it does, shown when the fixes are listed.
 * @param replacements the substitutions it makes, applied in order.
 * @param scope which text they may touch: prose unless given, so a fix cannot rewrite a template parameter or
 *   a link's target by accident.
 */
@JsExport
public fun createFix(
    name: String,
    description: String,
    replacements: Array<Replacement>,
    scope: TextScopeOptions? = null,
): Fix =
    Fix(
        ClientFix(
            name,
            description,
            replacements.map { ClientReplacement(it.pattern.toRegex(), it.replacement) },
            scopeOf(scope),
        )
    )

/** Runs of spaces inside a line reduced to one. Prose only: runs of spaces lay out tables and lists. */
@JsExport public val FIX_EXTRA_SPACES: Fix = Fix(Fixes.EXTRA_SPACES)

/** A range of years written with a hyphen given an en dash. */
@JsExport public val FIX_DATE_RANGES: Fix = Fix(Fixes.DATE_RANGES)

/** Exactly three dots given the ellipsis character. */
@JsExport public val FIX_ELLIPSIS: Fix = Fix(Fixes.ELLIPSIS)

/** Every fix this library ships, plus any that were registered, by name. */
@JsExport public fun allFixes(): Record<String, Fix> = Fixes.all.toRecord(::Fix)

/** The registered fix called [name], or `null`. */
@JsExport public fun fixNamed(name: String): Fix? = Fixes[name]?.let(::Fix)

/** Adds [fix] to the registry, replacing one of the same name. */
@JsExport
public fun registerFix(fix: Fix) {
    Fixes.register(fix.fix)
}

/**
 * The registered fixes [names] calls for, in that order.
 *
 * @throws IllegalArgumentException for one there is not, naming those there are.
 */
@JsExport
public fun fixesNamed(names: Array<String>): Array<Fix> =
    Fixes.named(names.toList()).map(::Fix).toTypedArray()

/** The language every chain of `Messages` ends at. */
@JsExport public const val MESSAGES_DEFAULT_LANGUAGE: String = ClientMessages.DEFAULT

/** Which languages `Messages` tries when one has no message, unless told otherwise. */
@JsExport
public fun messageFallbacks(): Record<String, Array<String>> =
    ClientMessages.FALLBACKS.toRecord { it.toTypedArray() }

/**
 * Messages from bundles already parsed.
 *
 * @param bundles each language's messages, by key.
 * @param fallbacks which languages to try when one has no message; `messageFallbacks()` unless given.
 */
@JsExport
public fun createMessages(
    bundles: Record<String, Record<String, String>>,
    fallbacks: Record<String, Array<String>>? = null,
): Messages {
    val parsed = bundles.toMap().mapValues { [_, messages] -> messages.toMap() }
    return Messages(
        if (fallbacks == null) ClientMessages.of(parsed)
        else ClientMessages(parsed, fallbacks.toMap().mapValues { [_, chain] -> chain.toList() })
    )
}

/**
 * Messages from JSON bundles, one per language. The format is MediaWiki's own, a flat object of key to
 * message with `@metadata` ignored, so a bundle can be taken from translatewiki unchanged.
 */
@JsExport
public fun messagesFromJson(bundles: Record<String, String>): Messages =
    Messages(ClientMessages.fromJson(bundles.toMap()))
