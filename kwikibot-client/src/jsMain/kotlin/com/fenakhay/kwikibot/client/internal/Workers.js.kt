package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.model.dump.nodeModule
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * One kind of work kwikibot's workers do: the answer to a message, and the buffers it moves back rather than
 * copies. A worker cannot be sent code, only messages, so each kind is registered under a name in every copy
 * of this module, and a message names the one it wants.
 */
internal typealias WorkerJob = (message: dynamic) -> Pair<dynamic, Array<dynamic>>

/** The kinds of work this module's workers do, by name. */
internal object WorkerJobs {
    private val jobs = HashMap<String, WorkerJob>()

    /** Lets workers do [job] for messages naming [kind]. Called as the module loads, in every thread. */
    fun register(kind: String, job: WorkerJob) {
        jobs[kind] = job
    }

    /**
     * The answer to [message] and what it transfers, or `null` for a message that is not kwikibot's. A
     * message naming no job registered here, or whose job fails, is answered with `failed`, so its sender is
     * not left waiting.
     */
    fun answer(message: dynamic): Pair<dynamic, Array<dynamic>>? {
        if (message == null || message.kwikibot != true) return null
        val job = jobs[message.kind as? String]
        val [answer, transfer] =
            if (job == null) {
                Pair(failure("no job named ${message.kind}"), emptyArray())
            } else {
                runCatching { job(message) }
                    .getOrElse { Pair(failure(it.message ?: it.toString()), emptyArray()) }
            }
        answer.kwikibot = true
        answer.id = message.id
        return Pair(answer, transfer)
    }

    private fun failure(why: String): dynamic {
        val answer: dynamic = js("({})")
        answer.failed = why
        return answer
    }
}

/**
 * On a worker, answers each message kwikibot sends it. Runs as the module loads, which is the one thing a
 * worker does on its own when given this module: a Node worker thread started with
 * `workerData.kwikibotWorker`, or a browser's Web Worker running `kwikibot/worker.mjs`.
 */
@Suppress("DEPRECATION", "unused")
@OptIn(ExperimentalStdlibApi::class)
@EagerInitialization
private val workerLoop: Unit = run {
    val threads = nodeModule("worker_threads")
    if (threads != null && threads.isMainThread == false && threads.workerData?.kwikibotWorker == true) {
        val port = threads.parentPort
        port.on("message") { message: dynamic ->
            WorkerJobs.answer(message)?.let { [answer, transfer] -> port.postMessage(answer, transfer) }
        }
    }
    val scope: dynamic =
        js(
            "typeof self !== 'undefined' && typeof WorkerGlobalScope !== 'undefined' && " +
                "self instanceof WorkerGlobalScope ? self : null"
        )
    if (threads == null && scope != null) {
        scope.addEventListener("message") { event: dynamic ->
            WorkerJobs.answer(event.data)?.let { [answer, transfer] -> scope.postMessage(answer, transfer) }
        }
    }
}

/** One worker, as [WorkerPool] talks to it. */
internal interface WorkerPort {
    /** Calls [message] with each of kwikibot's answers it sends, and [failed] if it fails. */
    fun listen(message: (dynamic) -> Unit, failed: () -> Unit)

    /** Sends it [message], moving the buffers in [transfer] to it. */
    fun post(message: dynamic, transfer: Array<dynamic>)

    /** Says it has work, which on Node keeps the process alive until it answers. */
    fun busy()

    /** Says it has none. */
    fun idle()

    fun terminate()
}

/** A Node worker thread running this module, which holds the process open only while it has work. */
internal class NodeWorkerPort(private val worker: dynamic) : WorkerPort {
    init {
        worker.unref()
    }

    override fun listen(message: (dynamic) -> Unit, failed: () -> Unit) {
        worker.on("message") { answer: dynamic -> if (answer?.kwikibot == true) message(answer) }
        worker.on("error") { _: dynamic -> failed() }
    }

    override fun post(message: dynamic, transfer: Array<dynamic>) {
        worker.postMessage(message, transfer)
    }

    override fun busy() {
        worker.ref()
    }

    override fun idle() {
        worker.unref()
    }

    override fun terminate() {
        worker.terminate()
    }
}

/** A browser's Web Worker running `kwikibot/worker.mjs`, which may also send messages of its own. */
internal class WebWorkerPort(private val worker: dynamic) : WorkerPort {
    override fun listen(message: (dynamic) -> Unit, failed: () -> Unit) {
        worker.addEventListener("message") { event: dynamic ->
            val data = event.data
            if (data != null && data.kwikibot == true) message(data)
        }
        worker.addEventListener("error") { _: dynamic -> failed() }
    }

    override fun post(message: dynamic, transfer: Array<dynamic>) {
        worker.postMessage(message, transfer)
    }

    override fun busy() = Unit

    override fun idle() = Unit

    override fun terminate() {
        worker.terminate()
    }
}

/** The options that start a Node worker thread on this module as one of kwikibot's workers. */
internal fun nodeWorkerOptions(): dynamic {
    val options: dynamic = js("({})")
    val data: dynamic = js("({})")
    data.kwikibotWorker = true
    options.workerData = data
    return options
}

/**
 * [workers] workers that [spawn] starts, each given one job at a time.
 *
 * A worker is busy only while it has a job: one with nothing to do is no reason for Node to stay, so work
 * nobody waits for does not keep the process alive, while work somebody is waiting for always has a job out.
 */
internal class WorkerPool(workers: Int, spawn: () -> WorkerPort) : AutoCloseable {
    private val outstanding = HashMap<WorkerPort, Int>()
    private val idle = Channel<WorkerPort>(workers)
    private val waiting = HashMap<Int, CancellableContinuation<dynamic>>()
    private val dead = HashSet<WorkerPort>()
    private val all = ArrayList<WorkerPort>()
    private val owners = HashMap<Int, WorkerPort>()
    private var nextId = 0

    init {
        repeat(workers) {
            val worker = spawn()
            worker.listen(
                message = { answer: dynamic ->
                    settled(worker)
                    val id = answer.id as Int
                    owners.remove(id)
                    val result: dynamic = if (answer.failed != undefined) null else answer
                    waiting.remove(id)?.resumeWith(Result.success(result))
                },
                failed = { abandon(worker) },
            )
            all.add(worker)
            val _ = idle.trySend(worker)
        }
    }

    /**
     * The answer of the next free worker to [message], sent as a job of [kind] with the buffers in [transfer]
     * moved to it, or `null` if the worker failed or could not do it, for the caller to do the work itself.
     */
    suspend fun run(kind: String, message: dynamic, transfer: Array<dynamic>): dynamic {
        val worker = idle.receive()
        try {
            if (worker in dead) return null
            return suspendCancellableCoroutine { continuation ->
                val id = nextId++
                waiting[id] = continuation
                owners[id] = worker
                continuation.invokeOnCancellation {
                    waiting.remove(id)
                    owners.remove(id)
                }
                message.kwikibot = true
                message.kind = kind
                message.id = id
                outstanding[worker] = (outstanding[worker] ?: 0) + 1
                worker.busy()
                worker.post(message, transfer)
            }
        } finally {
            val _ = idle.trySend(worker)
        }
    }

    /** A worker that fails answers nothing more: whoever waits on it is told to do the work themselves. */
    private fun abandon(worker: WorkerPort) {
        dead.add(worker)
        outstanding.remove(worker)
        worker.idle()
        val lost = owners.entries.filter { it.value === worker }.map { it.key }
        lost.forEach { id ->
            owners.remove(id)
            waiting.remove(id)?.resumeWith(Result.success(null))
        }
    }

    private fun settled(worker: WorkerPort) {
        val left = (outstanding[worker] ?: 1) - 1
        outstanding[worker] = left
        if (left == 0) worker.idle()
    }

    override fun close() {
        all.forEach { worker -> worker.terminate() }
    }
}
