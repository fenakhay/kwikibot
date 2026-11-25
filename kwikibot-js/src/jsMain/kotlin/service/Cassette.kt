import com.fenakhay.kwikibot.testkit.Cassette as ClientCassette
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.io.files.Path

/**
 * The HTTP a test sends and the answers it got, kept in a JSON file, so that a test recorded once against a
 * real wiki runs again without the network. Give it to `connectWith` or `createClient` as the `cassette`
 * option; everything the client sends goes through it, logging in and uploads included.
 *
 * A request is answered with the one recorded for the same method, URL and parameters, whatever their order,
 * each recorded answer in turn when it was asked more than once. `maxlag`, `origin`, `curtimestamp`,
 * `password`, `lgpassword`, `retype`, `oldpassword` and every parameter whose name ends in `token` are not
 * compared, and not written. Nor is any request header, nor any response header but `Location` and
 * `Retry-After`, and a token in an answer is written as `[redacted]+\`. A file in an upload is kept as its
 * name, size and SHA-256. A request with no recorded answer fails, naming the recorded request nearest to it.
 *
 * Works in Node only: in a browser, which has no filesystem, making one throws.
 */
@JsExport
public class Cassette internal constructor(internal val cassette: ClientCassette) {

    /** The file it was read from, or that `save` writes. */
    public val path: String
        get() = cassette.path.toString()

    /** Whether requests go on to the network and are recorded, rather than answered from the file. */
    public val isRecording: Boolean
        get() = cassette.isRecording

    /**
     * Writes what was recorded so far to the file, replacing any there; a replaying cassette leaves it as it
     * is. A cassette closed without it writes nothing, so a test that fails while recording leaves no partial
     * file for the next run to replay.
     */
    public fun save(): Promise<Unit> = cassetteScope.promiseVoid { cassette.save() }

    /** Releases its connections. Close the wikis and clients that use it first. */
    public fun close() {
        cassette.close()
    }

    /** Making cassettes. */
    public companion object {
        /** A cassette that sends every request on through `fetch` and records each answer, for `save`. */
        @OptIn(ExperimentalJsStatic::class)
        @JsStatic
        public fun record(path: String): Cassette {
            requireFileSystem("a cassette")
            return Cassette(ClientCassette.record(Path(path)))
        }

        /** A cassette that answers every request from the file at [path], and never reaches the network. */
        @OptIn(ExperimentalJsStatic::class)
        @JsStatic
        public fun replay(path: String): Cassette {
            requireFileSystem("a cassette")
            return Cassette(ClientCassette.replay(Path(path)))
        }

        /** A cassette that replays the file at [path] when there is one, and otherwise records. */
        @OptIn(ExperimentalJsStatic::class)
        @JsStatic
        public fun auto(path: String): Cassette {
            requireFileSystem("a cassette")
            return Cassette(ClientCassette.auto(Path(path)))
        }
    }
}

private val cassetteScope = CoroutineScope(SupervisorJob())
