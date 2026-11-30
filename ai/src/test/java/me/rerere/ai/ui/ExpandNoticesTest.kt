package me.rerere.ai.ui

import me.rerere.ai.core.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpandNoticesTest {
    private val tool = UIMessagePart.Tool(
        toolCallId = "t1",
        toolName = "echo",
        input = "{}",
        output = listOf(UIMessagePart.Text("ok")),
    )
    private val notice = UIMessagePart.Notice(title = "Sub-agent finished", text = "found 3 files")

    /** What a provider actually receives: role and parts, not local ids. */
    private fun wire(messages: List<UIMessage>) = messages.map { it.role to it.parts }

    @Test
    fun `messages without notices are passed through as the same instances`() {
        val messages = listOf(UIMessage.user("hi"), UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool)))
        val expanded = messages.expandNotices()
        assertEquals(messages.size, expanded.size)
        messages.indices.forEach { assertSame(messages[it], expanded[it]) }
    }

    @Test
    fun `a notice after tools becomes its own user message in place`() {
        val assistant = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(tool, notice, UIMessagePart.Text("done")),
        )
        val expanded = listOf(assistant).expandNotices()
        assertEquals(listOf(MessageRole.ASSISTANT, MessageRole.USER, MessageRole.ASSISTANT), expanded.map { it.role })
        assertEquals(listOf(tool), expanded[0].parts)
        assertEquals("found 3 files", (expanded[1].parts.single() as UIMessagePart.Text).text)
        assertTrue(expanded[1].isSynthetic)
        assertEquals(assistant.createdAt, expanded[1].createdAt)
    }

    @Test
    fun `a notice-only user message expands to plain user text`() {
        val expanded = listOf(UIMessage(role = MessageRole.USER, parts = listOf(notice))).expandNotices()
        assertEquals(1, expanded.size)
        assertEquals(MessageRole.USER, expanded.single().role)
    }

    @Test
    fun `adding a notice later leaves the earlier request prefix identical`() {
        val turn1 = listOf(
            UIMessage.user("start the build"),
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool, notice)),
        )
        val request1 = wire(turn1.expandNotices())

        val turn2 = turn1 + listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("ack"))),
            UIMessage(role = MessageRole.USER, parts = listOf(notice.copy(text = "build finished"))),
        )
        val request2 = wire(turn2.expandNotices())

        assertEquals(request1, request2.take(request1.size))
    }
}
