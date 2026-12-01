package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpstreamRunSupportTest {
    private fun toolPart(input: String, executed: Boolean, id: String = "c") = UIMessagePart.Tool(
        toolCallId = id,
        toolName = "ssh_exec",
        input = input,
        output = if (executed) listOf(UIMessagePart.Text("ok")) else emptyList(),
    )

    private fun assistant(vararg parts: UIMessagePart) =
        UIMessage(role = MessageRole.ASSISTANT, parts = parts.toList())

    private fun UIMessage.inputs() = getTools().map { it.input }

    @Test
    fun `executed tool inputs are redacted`() {
        val out = redactExecutedToolInputs(assistant(toolPart("""{"password":"hunter2"}""", executed = true)))
        assertEquals(listOf("""{"password":"[REDACTED]"}"""), out.inputs())
    }

    @Test
    fun `tool still waiting to run keeps its input`() {
        val message = assistant(toolPart("""{"password":"hunter2"}""", executed = false))
        assertSame(message, redactExecutedToolInputs(message))
    }

    @Test
    fun `calls made during the run trip the loop guard`() {
        val state = UpstreamRunState(listOf(UIMessage.user("go")))
        repeat(3) { state.record("send_sms", """{"to":"1"}""", 0L) }
        assertTrue(state.checkLoop("send_sms", """{"to":"1"}""", 0L).block)
    }

    @Test
    fun `calls already in the current turn are counted regardless of formatting`() {
        val prior = assistant(
            toolPart("""{ "a": 1 }""", executed = true, id = "1"),
            toolPart("""{ "a": 1 }""", executed = true, id = "2"),
            toolPart("""{ "a": 1 }""", executed = true, id = "3"),
        )
        val state = UpstreamRunState(listOf(UIMessage.user("go"), prior))
        assertTrue(state.checkLoop("ssh_exec", """{"a":1}""", System.currentTimeMillis()).block)
    }

    @Test
    fun `calls before the last user message are not counted`() {
        val old = assistant(
            toolPart("{}", executed = true, id = "1"),
            toolPart("{}", executed = true, id = "2"),
            toolPart("{}", executed = true, id = "3"),
        )
        val state = UpstreamRunState(listOf(UIMessage.user("a"), old, UIMessage.user("b")))
        assertFalse(state.checkLoop("ssh_exec", "{}", 0L).block)
    }

    @Test
    fun `six loop guard trips force the turn to end`() {
        val state = UpstreamRunState(emptyList())
        repeat(3) { state.record("t", "{}", 0L) }
        repeat(5) { state.checkLoop("t", "{}", 0L) }
        assertFalse(state.shouldForceEnd(elapsedMs = 0, budgetMs = 100))
        state.checkLoop("t", "{}", 0L)
        assertTrue(state.shouldForceEnd(elapsedMs = 0, budgetMs = 100))
    }

    @Test
    fun `exceeding the turn budget forces the turn to end`() {
        assertTrue(UpstreamRunState(emptyList()).shouldForceEnd(elapsedMs = 101, budgetMs = 100))
    }

    @Test
    fun `output mentioning error is still truncated`() {
        val short = listOf<UIMessagePart>(UIMessagePart.Text("short"))
        val out = processUpstreamToolOutput(listOf(UIMessagePart.Text("0 errors".repeat(10)))) { short }
        assertEquals(short, out)
    }

    @Test
    fun `blank output becomes the placeholder`() {
        val out = processUpstreamToolOutput(listOf(UIMessagePart.Text(" "))) { it }
        assertEquals(listOf(UIMessagePart.Text(EMPTY_TOOL_OUTPUT)), out)
    }

    @Test
    fun `tool exception becomes a short envelope without a stack trace`() {
        val out = runBlocking { runToolWithEnvelope { throw IllegalStateException("x".repeat(2000)) } }
        val text = (out.single() as UIMessagePart.Text).text
        assertTrue(text.contains("\"error\":\"tool_failed\""))
        assertTrue(text.contains("\"exception\":\"IllegalStateException\""))
        assertTrue(text.length < 700)
    }

    @Test
    fun `cancellation is not turned into an envelope`() {
        assertThrows(CancellationException::class.java) {
            runBlocking { runToolWithEnvelope { throw CancellationException("stop") } }
        }
    }
}
