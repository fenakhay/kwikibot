import com.fenakhay.kwikibot.bindings.client.sandboxOf
import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.ParseProperty as ClientParseProperty
import com.fenakhay.kwikibot.client.service.Parser
import com.fenakhay.kwikibot.client.service.RenderRequest
import com.fenakhay.kwikibot.client.service.TemplateSandbox
import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/** [options] as a sandbox on [wiki]. */
internal fun sandboxFrom(wiki: ClientWiki, options: TemplateSandboxOptions): TemplateSandbox =
    wiki.sandboxOf(options.prefixes?.asList(), options.title, options.text, options.contentModel)

/**
 * The wiki's own view of a page, reached as `wiki.render`: what it renders, and what it resolves to,
 * templates and all. Where a property is taken, it is one of those [ParseRequest.properties] lists.
 */
@JsExport
public class RenderService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /** What a page points at, which is what asking without properties reports. */
    public val contents: Array<ParseProperty>
        get() =
            ClientParseProperty.CONTENTS.map { it.argumentName().unsafeCast<ParseProperty>() }.toTypedArray()

    /** Every property, leaving out those kept only for compatibility. */
    public val all: Array<ParseProperty>
        get() = ClientParseProperty.ALL.map { it.argumentName().unsafeCast<ParseProperty>() }.toTypedArray()

    /** The headings of [page], in order, each with the `index` an edit takes as its section. */
    public fun sections(page: String): Promise<Array<RenderedSection>> = scope.promise {
        wiki.renderer.sections(wiki.ref(page)).map(::RenderedSection).toTypedArray()
    }

    /** The rendered HTML of the saved [page]. */
    public fun render(page: String): Promise<String> = scope.promise { wiki.renderer.render(wiki.ref(page)) }

    /** The rendered HTML of unsaved [wikitext], parsed as if it were at the title [context]. */
    public fun renderText(wikitext: String, context: String): Promise<String> = scope.promise {
        wiki.renderer.renderText(wikitext, wiki.ref(context))
    }

    /** What the saved [page] resolves to: only [properties], `contents` unless given. */
    public fun resolve(page: String, properties: Array<ParseProperty>? = null): Promise<ParsedPage> =
        scope.promise {
            ParsedPage(wiki.renderer.resolve(wiki.ref(page), parseProperties(properties)), wiki)
        }

    /** What unsaved [wikitext] would resolve to at the title [context], without saving it. */
    public fun resolveText(
        wikitext: String,
        context: String,
        properties: Array<ParseProperty>? = null,
    ): Promise<ParsedPage> = scope.promise {
        ParsedPage(wiki.renderer.resolveText(wikitext, wiki.ref(context), parseProperties(properties)), wiki)
    }

    /**
     * Parses what [request] names and reports the parts it asks for, all in one request. The one way to parse
     * with a sandbox. Rejects when it names both a page and a text, or neither, or a text without a context.
     */
    public fun parse(request: ParseRequest): Promise<ParsedPage> = scope.promise {
        val parsed =
            wiki.renderer.parse(
                RenderRequest(
                    ref(request.page),
                    request.text,
                    ref(request.context),
                    parseProperties(request.properties),
                    request.sandbox?.let { sandboxFrom(wiki, it) },
                    request.revision?.let(::revisionIdOf),
                    request.parser?.let { enumArgument<Parser>("parser", it.unsafeCast<String>()) },
                )
            )
        ParsedPage(parsed, wiki)
    }

    private fun ref(title: String?): PageRef? = title?.let { wiki.ref(it) }

    private fun parseProperties(properties: Array<ParseProperty>?): Set<ClientParseProperty> =
        properties?.map { enumArgument<ClientParseProperty>("properties", it.unsafeCast<String>()) }?.toSet()
            ?: ClientParseProperty.CONTENTS
}
