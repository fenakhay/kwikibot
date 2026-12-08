package com.fenakhay.kwikibot.client.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** What kwikibot's workers answer, and what a pool of them does when one cannot. */
class WorkersTest {

    private fun message(kind: String?): dynamic {
        val message: dynamic = js("({ kwikibot: true, id: 7 })")
        if (kind != null) message.kind = kind
        return message
    }

    /** A worker that answers in this thread a turn later, as a real one would, through [WorkerJobs]. */
    private class InlinePort : WorkerPort {
        private var answer: ((dynamic) -> Unit)? = null

        override fun listen(message: (dynamic) -> Unit, failed: () -> Unit) {
            answer = message
        }

        override fun post(message: dynamic, transfer: Array<dynamic>) {
            js("setTimeout")({ answer?.invoke(WorkerJobs.answer(message)!!.first) }, 0)
        }

        override fun busy() = Unit

        override fun idle() = Unit

        override fun terminate() = Unit
    }

    @Test
    fun `a message that is not kwikibot's is passed over and one naming no job is answered as failed`() {
        WorkerJobs.answer(js("({ id: 1 })")) shouldBe null
        WorkerJobs.answer(null) shouldBe null

        val unknown = WorkerJobs.answer(message("nothing-by-this-name"))!!.first
        (unknown.kwikibot as Boolean) shouldBe true
        (unknown.id as Int) shouldBe 7
        (unknown.failed as String) shouldBe "no job named nothing-by-this-name"
    }

    @Test
    fun `a pool gives a job's answer and nothing for a job that failed`() = runTest {
        WorkerJobs.register("test-double") { message ->
            val answer: dynamic = js("({})")
            answer.value = (message.value as Int) * 2
            Pair(answer, emptyArray())
        }
        WorkerJobs.register("test-failing") { error("it broke") }
        val pool = WorkerPool(2) { InlinePort() }

        val doubled = pool.run("test-double", js("({ value: 21 })"), emptyArray())
        (doubled.value as Int) shouldBe 42
        val failed: Any? = pool.run("test-failing", js("({})"), emptyArray())
        failed shouldBe null
        pool.close()
    }
}
