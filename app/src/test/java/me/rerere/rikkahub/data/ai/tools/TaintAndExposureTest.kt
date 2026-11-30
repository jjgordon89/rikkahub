package me.rerere.rikkahub.data.ai.tools

import kotlin.uuid.Uuid
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaintAndExposureTest {
    @Test
    fun `a web read taints later sms send`() {
        val id = Uuid.random()
        UntrustedTaint.clear(id)
        assertFalse(UntrustedTaint.requiresApproval(id, "send_sms"))
        UntrustedTaint.markIfUntrusted(id, "search_web")
        assertTrue(UntrustedTaint.requiresApproval(id, "send_sms"))
        assertFalse(UntrustedTaint.requiresApproval(id, "time_info"))
    }

    @Test
    fun `exposure narrows only when the query names a group`() {
        val id = Uuid.random()
        val names = listOf("termux_run_command", "search_web", "time_info", "send_sms")
        assertTrue(ToolExposurePlanner.select(id, names, "hello").size == names.size)
        val narrowed = ToolExposurePlanner.select(id, names, "please search the web")
        assertTrue("search_web" in narrowed)
        assertFalse("termux_run_command" in narrowed)
    }
}
