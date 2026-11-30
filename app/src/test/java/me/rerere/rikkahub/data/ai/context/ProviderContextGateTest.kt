package me.rerere.rikkahub.data.ai.context

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProviderContextGateTest {
    private fun msg(role: MessageRole, text: String, reasoning: String? = null) = UIMessage(
        role = role,
        parts = listOfNotNull(reasoning?.let { UIMessagePart.Reasoning(it) }, UIMessagePart.Text(text)),
    )

    private fun turn(label: String, size: Int) = listOf(
        msg(MessageRole.USER, label),
        msg(MessageRole.ASSISTANT, label + "x".repeat(size)),
    )

    @Test
    fun `under budget returns the same list`() {
        val messages = turn("a", 10)
        val result = ProviderContextGate.apply(messages, contextLength = 10_000, maxTokens = 100)
        assertSame(messages, result.messages)
        assertEquals(100, result.maxTokens)
        assertTrue(!result.trace.changed)
    }

    @Test
    fun `no window known means no gate`() {
        val messages = turn("a", 100_000)
        assertSame(messages, ProviderContextGate.apply(messages, contextLength = null, maxTokens = null).messages)
    }

    @Test
    fun `removes whole middle turns and protects system, first and active turns`() {
        val messages = listOf(msg(MessageRole.SYSTEM, "sys")) +
            turn("first", 900) + turn("second", 900) + turn("third", 900) + turn("fourth", 900) +
            msg(MessageRole.USER, "active")
        val snapshot = messages.toList()

        val result = ProviderContextGate.apply(messages, contextLength = 1_200, maxTokens = 100)
        val texts = result.messages.map { (it.parts.last() as UIMessagePart.Text).text.take(6) }

        assertEquals(snapshot, messages) // invariant 1: input untouched
        assertEquals(MessageRole.SYSTEM, result.messages.first().role)
        assertTrue("first" in texts && "firstx" in texts)
        assertTrue("active" in texts)
        assertTrue("fourth" in texts) // newest completed turn survives
        assertTrue("second" !in texts)
        assertEquals(result.trace.turnsRemoved * 2, result.trace.messagesRemoved) // turn-atomic
        assertTrue(result.trace.estimatedAfter <= result.trace.budgetTokens)
    }

    @Test
    fun `historical reasoning goes first and active-turn reasoning stays`() {
        val messages = listOf(
            msg(MessageRole.USER, "q1"),
            msg(MessageRole.ASSISTANT, "a1", reasoning = "r".repeat(4_000)),
            msg(MessageRole.USER, "q2"),
            msg(MessageRole.ASSISTANT, "a2", reasoning = "keep me"),
        )
        val result = ProviderContextGate.apply(messages, contextLength = 1_200, maxTokens = 100)
        assertEquals(1, result.trace.reasoningPartsDropped)
        assertEquals(0, result.trace.turnsRemoved)
        assertTrue(result.messages[1].parts.none { it is UIMessagePart.Reasoning })
        assertTrue(result.messages[3].parts.any { it is UIMessagePart.Reasoning })
    }

    @Test
    fun `a request that fits with a smaller reply is clamped, not pruned`() {
        val messages = turn("a", 1_500) + msg(MessageRole.USER, "now")
        val result = ProviderContextGate.apply(messages, contextLength = 1_200, maxTokens = 1_000)
        assertSame(messages, result.messages)
        assertEquals(1_000, result.trace.maxTokensClampedFrom)
        assertTrue(result.maxTokens!! < 1_000)
        assertTrue(result.maxTokens!! + result.trace.estimatedAfter <= 1_200)
    }

    @Test
    fun `protected part that cannot fit throws a context-limit error`() {
        val messages = listOf(msg(MessageRole.USER, "y".repeat(10_000)))
        try {
            ProviderContextGate.apply(messages, contextLength = 500, maxTokens = null)
            fail("expected overflow")
        } catch (e: ProviderContextOverflowException) {
            assertTrue(e.message!!.contains("maximum context length"))
        }
        assertTrue(ProviderContextGateLog.snapshot().last().overflow)
        assertNull(ProviderContextGateLog.snapshot().last().maxTokensClampedTo)
    }
}
