package me.rerere.rikkahub.data.ai.tools

import me.rerere.rikkahub.data.model.AssistantMemory
import me.rerere.rikkahub.data.repository.MemoryRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginAndMemoryTest {
    @Test
    fun `telegram cannot run shizuku even if yolo would apply elsewhere`() {
        assertNotNull(OriginPolicy.denial(ToolCallOrigin.Telegram, "shizuku_exec"))
        assertNull(OriginPolicy.denial(ToolCallOrigin.LocalChat, "shizuku_exec"))
        assertTrue(!OriginPolicy.yoloApplies(ToolCallOrigin.Telegram))
        assertTrue(OriginPolicy.yoloApplies(ToolCallOrigin.LocalChat))
    }

    @Test
    fun `memory selection stays inside the character budget`() {
        val rows = (1..40).map { AssistantMemory(id = it, content = "note-$it ".repeat(80) + if (it == 7) "disk backup" else "other") }
        val selected = MemoryRetriever.select(rows, query = "disk backup", budgetChars = 6_000, topK = 12)
        assertTrue(selected.isNotEmpty())
        assertTrue(selected.sumOf { it.content.length } <= 6_000)
        assertTrue(selected.first().content.contains("disk backup"))
        assertTrue(selected.size <= 12)
    }
}
