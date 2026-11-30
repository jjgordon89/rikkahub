package me.rerere.rikkahub.data.memory

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.MemoryContentGuard
import me.rerere.rikkahub.data.model.AssistantMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryConsolidationTest {
    private val zone = TimeZone.UTC
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun msg(role: MessageRole, text: String, at: Long, parts: List<UIMessagePart>? = null) = UIMessage(
        role = role,
        parts = parts ?: listOf(UIMessagePart.Text(text)),
        createdAt = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone),
    )

    @Test
    fun `only new user and assistant text inside the window is pending`() {
        val messages = listOf(
            msg(MessageRole.USER, "too old", now - 8 * day),
            msg(MessageRole.USER, "already read", now - 2 * day),
            msg(MessageRole.USER, "new", now - day),
            msg(MessageRole.SYSTEM, "system", now - day),
            msg(
                MessageRole.ASSISTANT, "", now - day,
                parts = listOf(UIMessagePart.Tool("t", "search_web", "{}", output = listOf(UIMessagePart.Text("page")))),
            ),
            msg(MessageRole.USER, "", now - day, parts = listOf(UIMessagePart.Notice("n", "event"))),
            msg(MessageRole.ASSISTANT, "reply", now - day / 2),
        )
        val pending = MemoryConsolidation.pendingMessages(messages, since = now - 2 * day, now = now, zone = zone)
        assertEquals(listOf("new", "reply"), pending.map { (it.parts.single() as UIMessagePart.Text).text })
    }

    @Test
    fun `transcript is bounded and only included conversations advance`() {
        val big = MemoryConsolidation.PendingConversation(
            "a", "A",
            (1..40).map { msg(MessageRole.USER, "x".repeat(5_000), now - 1000 + it) },
        )
        val second = MemoryConsolidation.PendingConversation("b", "B", listOf(msg(MessageRole.USER, "hi", now)))
        val transcript = MemoryConsolidation.buildTranscript(listOf(big, second), zone)
        assertTrue(transcript.text.length <= MemoryConsolidation.MAX_TRANSCRIPT_CHARS)
        assertTrue("a" in transcript.includedUntil)
        // The included time is the newest message that actually fit, not the conversation's newest.
        assertTrue(transcript.includedUntil.getValue("a") < now - 1000 + 40)
    }

    @Test
    fun `user and assistant messages are truncated to their caps`() {
        val conversation = MemoryConsolidation.PendingConversation(
            "a", "A",
            listOf(msg(MessageRole.ASSISTANT, "y".repeat(10_000), now)),
        )
        val text = MemoryConsolidation.buildTranscript(listOf(conversation), zone).text
        assertTrue(text.count { it == 'y' } == MemoryConsolidation.ASSISTANT_MESSAGE_CHARS)
    }

    @Test
    fun `parses json wrapped in prose and rejects garbage`() {
        val edits = MemoryConsolidation.parseEdits("Sure!\n{\"add\":[\"likes tea\"],\"delete\":[3]}\nDone")!!
        assertEquals(listOf("likes tea"), edits.add)
        assertEquals(listOf(3), edits.delete)
        assertNull(MemoryConsolidation.parseEdits("no json here"))
    }

    @Test
    fun `validation keeps scope, caps, guard and dedup`() {
        val existing = listOf(AssistantMemory(1, "Likes tea"), AssistantMemory(2, "Lives in Oslo"))
        val edits = MemoryConsolidation.Edits(
            add = listOf("likes tea", "card 4111111111111111", "x".repeat(600), "Prefers metric units") +
                (1..10).map { "fact $it" },
            update = listOf(
                MemoryConsolidation.UpdateEdit(2, "Lives in Bergen"),
                MemoryConsolidation.UpdateEdit(99, "other scope"),
                MemoryConsolidation.UpdateEdit(1, "will be deleted"),
            ),
            delete = listOf(1, 1, 42),
        )
        val result = MemoryConsolidation.validate(edits, existing) { MemoryContentGuard.rejectionReason(it) }

        assertEquals(listOf(1), result.edits.delete)
        assertEquals(listOf(MemoryConsolidation.UpdateEdit(2, "Lives in Bergen")), result.edits.update)
        assertEquals(MemoryConsolidation.MAX_ADDS, result.edits.add.size)
        assertEquals("Prefers metric units", result.edits.add.first())
        assertFalse(result.edits.add.any { "4111" in it || it.equals("likes tea", ignoreCase = true) })
        assertTrue(result.rejected >= 5)
    }

    @Test
    fun `budget is per calendar month`() {
        val store = object : BudgetStore {
            val map = HashMap<String, Long>()
            override fun get(key: String) = map[key] ?: 0L
            override fun put(key: String, value: Long) { map[key] = value }
        }
        var clock = java.time.LocalDate.of(2026, 11, 30).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val budget = MemoryBudget(store, clock = { clock }, monthlyLimit = 1_000)
        budget.record(900)
        assertTrue(budget.canSpend())
        budget.record(200)
        assertFalse(budget.canSpend())
        clock += 2 * day // December
        assertTrue(budget.canSpend())
        assertEquals(0, budget.used())
    }
}
