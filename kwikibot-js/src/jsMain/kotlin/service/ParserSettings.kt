import com.fenakhay.kwikibot.wikitext.MagicWords as ClientMagicWords
import com.fenakhay.kwikibot.wikitext.ParseOptions as ClientParseOptions
import com.fenakhay.kwikibot.wikitext.TitleRules as ClientTitleRules

/** What en.wikipedia and en.wiktionary parse with. Its lists are Wikimedia's own. */
@JsExport public fun defaultParseOptions(): ParseOptions = ParseOptions(ClientParseOptions.DEFAULT)

/** Parse options for a wiki that is not open, with what [options] gives in place of Wikimedia's. */
@JsExport
public fun createParseOptions(options: ParseOptionsInit): ParseOptions {
    val defaults = ClientParseOptions.DEFAULT
    return ParseOptions(
        ClientParseOptions(
            options.extensionTags?.toSet() ?: defaults.extensionTags,
            options.parsedTags?.toSet() ?: defaults.parsedTags,
            options.preprocessedTags?.toSet() ?: defaults.preprocessedTags,
            options.htmlTags?.toSet() ?: defaults.htmlTags,
            options.protocols?.toList() ?: defaults.protocols,
            options.languageConversion ?: defaults.languageConversion,
            options.fileNamespaces?.toSet() ?: defaults.fileNamespaces,
        )
    )
}

/** Names recognised in `{{...}}`, those in [caseSensitive] compared exactly, the others ignoring case. */
@JsExport
public fun createMagicWords(caseSensitive: Array<String>, caseInsensitive: Array<String>): MagicWords =
    MagicWords(ClientMagicWords(caseSensitive.toSet(), caseInsensitive.toSet()))

/** The rules every MediaWiki starts from. Its tables are the core ones. */
@JsExport public fun defaultTitleRules(): TitleRules = TitleRules(ClientTitleRules.DEFAULT)

/** Title rules for a wiki that is not open, with what [options] gives in place of the core ones. */
@JsExport
public fun createTitleRules(options: TitleRulesInit): TitleRules {
    val defaults = ClientTitleRules.DEFAULT
    return TitleRules(
        ClientTitleRules(
            options.namespaces?.toMap() ?: defaults.namespaces,
            options.canonicalNames?.toMap()?.mapKeys { it.key.toInt() } ?: defaults.canonicalNames,
            options.caseSensitive?.toSet() ?: defaults.caseSensitive,
            options.functions?.words ?: defaults.functions,
            options.variables?.words ?: defaults.variables,
            options.substitutions?.toSet() ?: defaults.substitutions,
            options.modifiers?.toSet() ?: defaults.modifiers,
        )
    )
}

/** MediaWiki's own ids for the core parser functions, whatever a wiki calls them. */
@JsExport public fun coreFunctionIds(): Array<String> = ClientTitleRules.CORE_FUNCTION_IDS.toTypedArray()
