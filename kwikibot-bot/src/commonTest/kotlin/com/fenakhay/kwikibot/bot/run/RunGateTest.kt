package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.BeforeWrite
import com.fenakhay.kwikibot.net.transport.WriteWithheld
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** The gate a run's writes pass through, asked once a write may start and again right before it is sent. */
class RunGateTest {

    private val edit = ApiRequest(mapOf("action" to "edit"))

    /** A write as a transport makes it: asks the gate in its context, and is held back when told no. */
    private suspend fun send(): String {
        val refusal = BeforeWrite.refusalInContext(edit, ApiEndpoint("test.example.org"))
        if (refusal != null) throw WriteWithheld(edit, refusal)
        return "sent"
    }

    @Test
    fun `a policy that cannot be read right before the write holds it back and stops the run for that`() =
        runTest {
            var asked = 0
            val gate = RunGate(StopPolicy { if (++asked == 1) true else error("unreachable") }, null, 1)

            gate.writing({ "not attempted" }) { send() } shouldBe "not attempted"

            gate.reason shouldBe StopReason.POLICY_UNREACHABLE
            gate.stopped shouldBe true
        }

    @Test
    fun `a write held back by something other than the run's own policy stops it as the policy would`() =
        runTest {
            val gate = RunGate(StopPolicy.NONE, null, 1)

            gate.writing({ "not attempted" }) { throw WriteWithheld(edit, "a host held it back") } shouldBe
                "not attempted"

            gate.reason shouldBe StopReason.POLICY
        }

    @Test
    fun `a check around the run is still asked about the run's writes`() = runTest {
        val gate = RunGate(StopPolicy.NONE, null, 1)

        withContext(BeforeWrite { _, _ -> "read only here" }) {
            gate.writing({ "not attempted" }) { send() } shouldBe "not attempted"
        }

        gate.reason shouldBe StopReason.POLICY
    }

    @Test
    fun `a write the policy lets through both times is sent`() = runTest {
        val gate = RunGate(StopPolicy.NONE, null, 1)

        gate.writing({ "not attempted" }) { send() } shouldBe "sent"

        gate.stopped shouldBe false
    }
}
