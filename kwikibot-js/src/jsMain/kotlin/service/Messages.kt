import com.fenakhay.kwikibot.bot.fix.Messages as ClientMessages

/**
 * Edit summaries and other text in the language of the wiki being edited. Bundles are keyed by language and
 * support `$1` placeholders and `{{PLURAL:}}`, by the language's CLDR rule. A key missing in the language
 * falls back through its chain and then to English; one missing everywhere comes back as the key itself.
 */
@JsExport
public class Messages internal constructor(private val messages: ClientMessages) {

    /** The message for [key] in [language], with `$1`, `$2`… replaced by [values] in order. */
    public fun get(key: String, language: String, values: Array<MessageValue> = emptyArray()): String =
        messages.get(key, language, *values)

    /** Whether [key] exists in [language] or anything it falls back to. */
    public fun has(key: String, language: String): Boolean = messages.has(key, language)

    /** The languages this holds messages for. */
    public val languages: Array<String>
        get() = messages.languages.toTypedArray()

    /** The languages tried for [language], in order, ending in English. */
    public fun chain(language: String): Array<String> = messages.chain(language).toTypedArray()
}
