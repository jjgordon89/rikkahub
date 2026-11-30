package me.rerere.rikkahub.data.ai.diagnostics

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestBreakdownTest {
    @Test
    fun `splits system history and tool output without retaining text`() {
        val messages = listOf(
            UIMessage(role = MessageRole.SYSTEM, parts = listOf(UIMessagePart.Text("sys"))),
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(
                    UIMessagePart.Tool(
                        toolCallId = "1",
                        toolName = "echo",
                        input = "{}",
                        output = listOf(UIMessagePart.Text("hello")),
                    )
                ),
            ),
        )
        val breakdown = buildRequestBreakdown(messages, memoryChars = 8)
        assertEquals(3, breakdown.systemChars)
        assertEquals(8, breakdown.memoryChars)
        assertEquals(5, breakdown.toolOutputChars)
        assertEquals("sys".length + "echo".length + "{}".length, breakdown.systemChars + breakdown.historyChars)
    }

    @Test
    fun `cache ratio uses provider counts only`() {
        val breakdown = buildRequestBreakdown(
            messages = emptyList(),
            promptTokens = 100,
            cachedTokens = 25,
        )
        assertEquals(0.25, breakdown.cacheHitRatio!!, 0.001)
    }
}
