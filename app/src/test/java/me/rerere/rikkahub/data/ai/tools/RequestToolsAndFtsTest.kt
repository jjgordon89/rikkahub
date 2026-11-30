package me.rerere.rikkahub.data.ai.tools

import kotlin.uuid.Uuid
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.AssistantMemory
import me.rerere.rikkahub.data.repository.MemoryRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestToolsAndFtsTest {
    private val names = listOf(
        "termux_run_command", "search_web", "time_info", "send_sms", ToolExposurePlanner.REQUEST_TOOLS_NAME,
    )

    @Test
    fun `request_tools is hidden until the conversation narrows`() {
        val id = Uuid.random()
        val exposed = ToolExposurePlanner.select(id, names, "hello there")
        assertFalse(ToolExposurePlanner.REQUEST_TOOLS_NAME in exposed)
        assertTrue("termux_run_command" in exposed)
    }

    @Test
    fun `request_tools widens the next step and never invents a tool`() = runBlocking {
        val id = Uuid.random()
        val narrowed = ToolExposurePlanner.select(id, names, "search the web for it")
        assertFalse("termux_run_command" in narrowed)
        assertTrue(ToolExposurePlanner.REQUEST_TOOLS_NAME in narrowed)

        val output = ToolExposurePlanner.requestToolsTool(id).execute(buildJsonObject { put("group", "shell") })
        assertTrue((output.single() as UIMessagePart.Text).text.contains("\"ok\":true"))
        val widened = ToolExposurePlanner.exposed(id, names)
        assertTrue("termux_run_command" in widened)
        assertTrue(widened.all { it in names })

        ToolExposurePlanner.requestToolsTool(id).execute(buildJsonObject { put("group", "all") })
        assertEquals(names - ToolExposurePlanner.REQUEST_TOOLS_NAME, ToolExposurePlanner.exposed(id, names))
    }

    @Test
    fun `unknown group is refused`() = runBlocking {
        val output = ToolExposurePlanner.requestToolsTool(Uuid.random())
            .execute(buildJsonObject { put("group", "root") })
        assertTrue((output.single() as UIMessagePart.Text).text.contains("unknown_group"))
    }

    @Test
    fun `fts ranking reorders but does not drop scorer hits`() {
        val rows = listOf(
            AssistantMemory(1, "likes tea"),
            AssistantMemory(2, "server disk is full"),
            AssistantMemory(3, "prefers dark mode"),
        )
        val picked = MemoryRetriever.select(rows, query = "disk", topK = 2, ftsRanking = listOf(3))
        assertEquals(listOf(3, 2), picked.map { it.id })
        assertEquals(listOf(2, 1), MemoryRetriever.select(rows, query = "disk", topK = 2).map { it.id })
    }
}
