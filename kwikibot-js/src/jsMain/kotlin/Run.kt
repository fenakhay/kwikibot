import com.fenakhay.kwikibot.bindings.bot.RunChange
import com.fenakhay.kwikibot.bindings.bot.runWithDefaults
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.client.Wiki as ClientWiki

/** The run `Wiki.run` describes, on [wiki]. */
internal suspend fun runBot(
    wiki: ClientWiki,
    titles: Array<String>,
    summary: String,
    transform: (text: String, title: String) -> Awaitable<String?>,
    save: Boolean,
    onChange: ((change: Change) -> Unit)?,
    stopPage: String? = null,
    stopPolicy: StopPolicy? = null,
    maxEdits: Int? = null,
    onOutcome: ((PageOutcome) -> Unit)? = null,
): RunReport {
    val report =
        wiki.runWithDefaults(
            titles.asList(),
            summary,
            { text, title ->
                when (val changed = settledCall { transform(text, title) }) {
                    null -> null
                    is String -> changed
                    else ->
                        throw IllegalArgumentException(
                            "the transform for $title returned neither text nor null"
                        )
                }
            },
            save,
            onChange?.let { changes(it) },
            stopPage,
            stopPolicy,
            maxEdits,
            onOutcome,
        )
    return RunReport(report, wiki.namespaces)
}

/** [onChange], as the run calls it with each change, its rejections reported. */
private fun changes(onChange: (change: Change) -> Unit): (RunChange) -> Unit {
    val rejections = ObserverReport("onChange")
    return { changed ->
        fromJs {
            rejections.reportRejection(
                onChange(Change(changed.title, changed.diff, changed.revision?.value?.toDouble()))
                    .unsafeCast<Any?>()
            )
        }
    }
}
