package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.ToolCallOrigin
import me.rerere.rikkahub.data.safety.EmergencyStopGate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpstreamAgentDriverTest {
    private val model = Model(modelId = "test-model")
    private val provider = ScriptedProvider()
    private var executed = 0

    @Before
    fun clearStop() = EmergencyStopGate.reset()

    @After
    fun resetStop() = EmergencyStopGate.reset()

    private fun tool(name: String = "echo", needsApproval: Boolean = false) = Tool(
        name = name,
        description = name,
        needsApproval = { needsApproval },
        execute = {
            executed++
            listOf(UIMessagePart.Text("ok"))
        },
    )

    private fun drive(
        messages: List<UIMessage> = listOf(UIMessage.user("go")),
        tools: List<Tool> = listOf(tool()),
        compact: suspend (List<UIMessage>) -> List<UIMessage>? = { null },
        autoApprove: Boolean = false,
        maxSteps: Int = 16,
    ): List<List<UIMessage>> = runBlocking {
        driveUpstreamAgent(
            request = AgentRequest(
                provider = provider,
                providerSetting = ProviderSetting.OpenAI(),
                messages = messages,
                tools = tools,
                maxSteps = maxSteps,
            ),
            callbacks = UpstreamCallbacks(
                prepareStep = { StepRequest(it, TextGenerationParams(model = model)) },
                isToolAutoApproved = { autoApprove },
                onAfterToolExecution = compact,
            ),
            conversationId = null,
            toolOrigin = ToolCallOrigin.LocalChat,
            turnBudgetMs = 60_000,
            clock = { 0L },
        ).toList().filterIsInstance<UpstreamEvent.Messages>().map { it.messages }
    }

    private fun List<List<UIMessage>>.toolParts() = last().last().getTools()

    private fun UIMessagePart.Tool.text() = output.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }

    @Test
    fun `every update carries the full history so callers can merge by position`() {
        provider.say("hello")
        val messages = listOf(UIMessage.user("a"), UIMessage.user("b"))

        val updates = drive(messages = messages)

        assertTrue(updates.isNotEmpty())
        updates.forEach { update ->
            assertEquals(messages.map { it.id }, update.dropLast(1).map { it.id })
            assertEquals(MessageRole.ASSISTANT, update.last().role)
        }
    }

    @Test
    fun `safety blocked call is refused without prompting`() {
        EmergencyStopGate.stop()
        provider.call("c1", "echo")
        provider.say("done")

        val part = drive(tools = listOf(tool(needsApproval = true))).toolParts().single()

        assertTrue(part.approvalState is ToolApprovalState.Denied)
        assertTrue(part.text().contains("emergency stop"))
        assertEquals(0, executed)
    }

    @Test
    fun `unknown tool gets a short envelope without a stack trace`() {
        provider.call("c1", "nope")
        provider.say("done")

        val text = drive().toolParts().single().text()

        assertTrue(text, text.contains("\"error\":\"tool_not_found\""))
        assertFalse(text, text.contains("\\n\\tat "))
    }

    @Test
    fun `unparseable arguments get a short envelope without a stack trace`() {
        provider.call("c1", "echo", """{"a":""")
        provider.say("done")

        val text = drive().toolParts().single().text()

        assertTrue(text, text.contains("\"error\":\"invalid_tool_args\""))
        assertFalse(text, text.contains("\\n\\tat "))
        assertEquals(0, executed)
    }

    @Test
    fun `a second compaction in the same turn does not end it`() {
        provider.call("c1", "echo", """{"n":1}""")
        provider.call("c2", "echo", """{"n":2}""")
        provider.say("final")

        val updates = drive(compact = { it })

        assertEquals(3, provider.requests)
        assertTrue(updates.last().last().parts.any { it is UIMessagePart.Text && it.text == "final" })
    }

    @Test
    fun `step limit spans compaction restarts`() {
        repeat(5) { provider.call("c$it", "echo", """{"n":$it}""") }

        drive(compact = { it }, maxSteps = 3)

        assertEquals(3, provider.requests)
    }

    @Test
    fun `answered calls from this run count toward the loop guard`() {
        val answered = (1..3).map {
            UIMessagePart.Tool(
                toolCallId = "a$it",
                toolName = "echo",
                input = "{}",
                output = emptyList(),
                approvalState = ToolApprovalState.Answered("no"),
            )
        }
        val pending = UIMessage(role = MessageRole.ASSISTANT, parts = answered)
        provider.call("c1", "echo")
        provider.say("done")

        val last = drive(messages = listOf(UIMessage.user("go"), pending)).toolParts().last()

        assertTrue(last.text(), last.text().contains("loop_detected"))
        assertEquals(0, executed)
    }

    @Test
    fun `auto approved tool runs and typed credentials are redacted in updates`() {
        provider.call("c1", "echo", """{"password":"hunter2"}""")
        provider.say("done")

        val part = drive(tools = listOf(tool(needsApproval = true)), autoApprove = true).toolParts().single()

        assertEquals("""{"password":"[REDACTED]"}""", part.input)
        assertEquals(1, executed)
    }

    private class ScriptedProvider : Provider<ProviderSetting> {
        private val script = ArrayDeque<List<StreamChunk>>()
        var requests = 0

        fun say(text: String) {
            script.add(
                listOf(
                    StreamChunk.TextStart("t$requests${script.size}"),
                    StreamChunk.TextDelta("t$requests${script.size}", text),
                    StreamChunk.TextEnd("t$requests${script.size}"),
                    StreamChunk.Finish(finishReason = "stop"),
                )
            )
        }

        fun call(id: String, name: String, input: String = "{}") {
            script.add(
                listOf(
                    StreamChunk.ToolCallStart(id, name),
                    StreamChunk.ToolCallDelta(id, inputDelta = input),
                    StreamChunk.ToolCallEnd(id),
                    StreamChunk.Finish(finishReason = "stop"),
                )
            )
        }

        override suspend fun streamText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ) = flow {
            requests++
            script.removeFirst().forEach { emit(it) }
        }

        override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

        override suspend fun generateText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): TextGenerationResult = error("not used")

        override suspend fun generateImage(providerSetting: ProviderSetting, params: ImageGenerationParams) =
            error("not used")
    }
}
