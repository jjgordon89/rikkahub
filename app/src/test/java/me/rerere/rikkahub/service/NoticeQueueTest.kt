package me.rerere.rikkahub.service

import me.rerere.ai.ui.UIMessagePart
import me.rerere.workspace.BackgroundStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeQueueTest {
    private fun notice(text: String) = UIMessagePart.Notice(title = "t", text = text)

    @Test
    fun `same key replaces in place and withdraw drops only that key`() {
        val queue = MessageQueue()
        queue.post("a", notice("a1"))
        queue.post("b", notice("b1"))
        queue.post("a", notice("a2"))
        assertEquals(listOf("a", "b"), queue.state.value.notices.map { it.key })
        queue.withdraw("b")
        assertEquals(listOf("a2"), queue.takeNotices().map { it.text })
        assertTrue(queue.takeNotices().isEmpty())
    }

    @Test
    fun `pause blocks notice turns but not delivery into a running turn`() {
        val queue = MessageQueue()
        queue.post("a", notice("x"))
        assertTrue(queue.shouldStartNoticeTurn())
        queue.pause()
        assertFalse(queue.shouldStartNoticeTurn())
        assertEquals(1, queue.takeNotices().size)
    }

    @Test
    fun `a waiting user message goes first, notices ride along`() {
        val queue = MessageQueue()
        queue.post("a", notice("x"))
        queue.enqueue(listOf(UIMessagePart.Text("hi")))
        assertFalse(queue.shouldStartNoticeTurn())
        assertEquals("hi", (queue.takeNext()!!.parts.single() as UIMessagePart.Text).text)
        assertTrue(queue.shouldStartNoticeTurn())
    }

    @Test
    fun `a queued message keeps the surface that sent it`() {
        val queue = MessageQueue()
        queue.enqueue(listOf(UIMessagePart.Text("from web")), origin = me.rerere.rikkahub.data.ai.tools.ToolCallOrigin.WebServer)
        queue.enqueue(listOf(UIMessagePart.Text("from app")), origin = me.rerere.rikkahub.data.ai.tools.ToolCallOrigin.LocalChat)
        assertEquals(me.rerere.rikkahub.data.ai.tools.ToolCallOrigin.WebServer, queue.takeNext()!!.origin)
        assertEquals(me.rerere.rikkahub.data.ai.tools.ToolCallOrigin.LocalChat, queue.takeNext()!!.origin)
    }

    @Test
    fun `web server gets no yolo and no privileged tools`() {
        val web = me.rerere.rikkahub.data.ai.tools.ToolCallOrigin.WebServer
        assertFalse(me.rerere.rikkahub.data.ai.tools.OriginPolicy.yoloApplies(web))
        assertTrue(me.rerere.rikkahub.data.ai.tools.OriginPolicy.denial(web, "shizuku_exec") != null)
        assertTrue(me.rerere.rikkahub.data.ai.tools.OriginPolicy.denial(web, "send_sms") != null)
    }

    @Test
    fun `background exit text is bounded and names the command`() {
        val status = BackgroundStatus(
            id = "bg_3", command = "make all", cwd = "", running = false, exitCode = 2,
            startedAtMillis = 0, stdout = "line\n".repeat(5_000), stderr = "boom",
            droppedStdout = 100, droppedStderr = 0,
        )
        val text = NoticeTexts.backgroundExit(status)
        assertTrue(text.contains("bg_3") && text.contains("code 2") && text.contains("make all"))
        assertTrue(text.contains("boom"))
        assertTrue(text.contains("earlier chars omitted"))
        assertTrue(text.length < NoticeTexts.TAIL_CHARS * 2 + 500)
    }
}
