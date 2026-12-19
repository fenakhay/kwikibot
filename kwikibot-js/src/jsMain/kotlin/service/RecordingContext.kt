import com.fenakhay.kwikibot.bindings.fleet.recordingContextWithDefaults
import kotlinx.io.files.Path

/**
 * A `RunContext` for testing a bot with no fleet behind it: it writes down what the bot says, and answers as
 * told. `open` gives back another handle on the same wiki, and `step` runs in the same context.
 */
@JsExport
public class RecordingContext(wiki: Wiki, options: RecordingOptions? = null) {
    private val recording =
        recordingContextWithDefaults(
            wiki.wiki,
            { question -> fromJs { options?.answer?.invoke(questionOf(question)) } == true },
            options?.stopPolicy?.policy,
            options?.options?.options,
            options?.arguments?.asList(),
            options?.directory?.let(::Path),
        )

    private val namespaces = wiki.wiki.namespaces

    /** What to hand the bot. */
    public val context: RunContext = RunContext(recording, wiki.scope, js("new AbortController()").signal)

    /** Everything said, in order. */
    public val said: Array<String>
        get() = recording.said.toTypedArray()

    /** Everything asked, in order. */
    public val asked: Array<Question>
        get() = recording.asked.map(::questionOf).toTypedArray()

    /** Every page handed to `outcomes`, in order. */
    public val pages: Array<PageOutcome>
        get() = recording.pages.map { PageOutcome(it, namespaces) }.toTypedArray()

    /** The total of what was passed to `expect`. */
    public val expected: Int
        get() = recording.expected

    /** The first reason passed to `stopped`. */
    public val stoppedBecause: String?
        get() = recording.stoppedBecause
}
