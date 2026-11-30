package me.rerere.rikkahub.data.ai

import java.io.File
import me.rerere.rikkahub.data.ai.tools.ToolOutputLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1HardeningTest {
    @Test
    fun `tool output over the cap keeps a tail and a pointer`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "tool-limit-test").apply { mkdirs() }
        val text = "line\n".repeat(5_000)
        val limited = ToolOutputLimiter.limit("call-1", text, dir, capChars = 200)
        assertTrue(limited.truncated)
        assertTrue(limited.inline.contains("Full output saved to:"))
        assertTrue(limited.inline.length < text.length)
        assertTrue(File(dir, "call-1.txt").readText().length == text.length)
    }

    @Test
    fun `dsml recovery is whitelist-bounded and does not auto-approve`() {
        val text = "<tool_call>echo {\"x\":1}</tool_call><tool_call>rm {\"y\":1}</tool_call>"
        val calls = DsmlToolCallRecovery.recover(text, allowedToolNames = setOf("echo"))
        assertEquals(1, calls.size)
        assertEquals("echo", calls[0].toolName)
        assertTrue(calls[0].approvalState is me.rerere.ai.ui.ToolApprovalState.Pending)
        assertTrue(DsmlToolCallRecovery.recover("x".repeat(70_000), setOf("echo")).isEmpty())
    }
}
