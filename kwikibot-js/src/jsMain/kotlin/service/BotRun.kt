import com.fenakhay.kwikibot.bindings.bot.botRunWithDefaults
import com.fenakhay.kwikibot.bindings.common.Setting
import com.fenakhay.kwikibot.bot.BotPolicy as ClientBotPolicy
import com.fenakhay.kwikibot.bot.run.BotReport as ClientBotReport
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.bot.run.PageOutcome as ClientPageOutcome
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** The largest number of refusals and failures a report keeps in its `problems`. */
@JsExport public const val BOT_REPORT_PROBLEM_LIMIT: Int = ClientBotReport.PROBLEM_LIMIT

/** Leaves the page a transform is working on alone, with a reason the outcome records. Does not return. */
@JsExport public fun skipPage(reason: String): Nothing = throw SkipPageError(reason)

/** A function reporting each outcome to every one of [handlers], in order, as `onOutcome` takes one. */
@JsExport
public fun reportTo(handlers: Array<(outcome: PageOutcome) -> Unit>): (outcome: PageOutcome) -> Unit =
    { outcome ->
        handlers.forEach { it(outcome) }
    }

/** The run [options] describe, on [wiki]. */
internal suspend fun botRunWith(wiki: ClientWiki, options: BotRunOptions): BotReport {
    val namespaces = wiki.namespaces
    val report =
        wiki.botRunWithDefaults(
            transform = { page ->
                try {
                    editFrom(settledCall { options.transform(Page(page, namespaces)) })
                } catch (e: SkipPageError) {
                    skip(e.reason)
                }
            },
            source = options.source.unsafeCast<PageSource?>()?.source,
            createMissing = options.createMissing?.let { create -> creating(create, namespaces) },
            dryRun = options.dryRun,
            readConcurrency = options.readConcurrency,
            readBatch = options.readBatch,
            writeConcurrency = options.writeConcurrency,
            limit = options.limit,
            maxEdits = options.maxEdits,
            conflictRetries = options.conflictRetries,
            stopPolicy = options.stopPolicy?.policy,
            exclusionPolicy = exclusionOf(options),
            onOutcome =
                options.onOutcome?.let { handler ->
                    val rejections = ObserverReport("onOutcome")
                    val observer: (ClientPageOutcome) -> Unit = { outcome ->
                        fromJs {
                            rejections.reportRejection(
                                handler(PageOutcome(outcome, namespaces)).unsafeCast<Any?>()
                            )
                        }
                    }
                    observer
                },
            onFinished =
                options.onFinished?.let { handler ->
                    val rejections = ObserverReport("onFinished")
                    val observer: (ClientBotReport) -> Unit = { report ->
                        fromJs {
                            rejections.reportRejection(
                                handler(BotReport(report, namespaces)).unsafeCast<Any?>()
                            )
                        }
                    }
                    observer
                },
            state = options.state?.state,
            resume = options.resume,
            stateVersion = options.stateVersion,
            retryFailures = options.retryFailures,
            common = options.common?.options,
            config = options.config?.config,
        )
    return BotReport(report, namespaces)
}

/** [create], as the run calls it with each missing page. */
private fun creating(
    create: (title: String) -> Awaitable<PageEdit?>,
    namespaces: NamespaceMap,
): suspend BotRunBuilder.(PageRef) -> Edit? = { ref ->
    try {
        editFrom(settledCall { create(namespaces.format(ref.title)) })
    } catch (e: SkipPageError) {
        skip(e.reason)
    }
}

/** What [options] says about exclusions: left alone when it says nothing, which `null` itself does not. */
private fun exclusionOf(options: BotRunOptions): Setting<ClientBotPolicy> {
    val given: dynamic = options.asDynamic().exclusionPolicy
    if (given === undefined) return Setting.Default
    return given.unsafeCast<BotPolicy?>()?.policy?.let { Setting.Value(it) } ?: Setting.Off
}

private fun editFrom(result: Any?): Edit? {
    if (result == null) return null
    val edit = result.unsafeCast<PageEdit>()
    val text: dynamic = edit.text
    val summary: dynamic = edit.summary
    require(jsTypeOf(text) == "string" && jsTypeOf(summary) == "string") {
        "a transform returns null or an object with a text and a summary"
    }
    return Edit(
        edit.text,
        edit.summary,
        edit.minor ?: false,
        edit.tags?.toList().orEmpty(),
        edit.section,
        edit.createOnly ?: false,
        sectionTitle = edit.sectionTitle,
        bot = edit.bot,
        guards = edit.guards?.let { if (it == "none") EditGuards.NONE else EditGuards.parse(it) },
    )
}
