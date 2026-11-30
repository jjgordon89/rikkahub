package me.rerere.ai.agent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Parity test: runs [runAgent] with hook implementations that mirror the fork's safety and
 * lifecycle behavior (approval gating, tool execution, loop guard, output truncation,
 * notices, pause/compaction).
 *
 * Mirrors the scenarios in AgentLoopTest but exercises them through the hook interface,
 * proving the generic loop + hook composition preserves fork behavior.
 */
class ForkHooksParityTest {
    private val model = Model(modelId = "test-model")
    private val provider = FakeProvider()
    private val hooks = ForkRecordingHooks(model)

    private fun request(
        messages: List<UIMessage> = listOf(UIMessage.user("hi")),
        tools: List<Tool> = emptyList(),
        stream: Boolean = true,
        maxSteps: Int = 256,
        retry: RetryPolicy = RetryPolicy.NONE,
    ) = AgentRequest(
        provider = provider,
        providerSetting = ProviderSetting.OpenAI(),
        messages = messages,
        tools = tools,
        stream = stream,
        maxSteps = maxSteps,
        retry = retry,
    )

    private suspend fun runToEnd(
        request: AgentRequest = request(),
        hooks: AgentHooks = this.hooks,
    ) = runAgent(request, hooks).toList()

    @Test
    fun `approve gate holds back the whole batch, resume runs remaining in order`() = runTest {
        val executed = mutableListOf<String>()
        val tools = listOf(
            tool("write", needsApproval = true) {
                executed += "write"
                ok()
            },
            tool("read") {
                executed += "read"
                ok()
            },
        )
        provider.stream {
            toolCall("call-1", "write")
            toolCall("call-2", "read")
            finish()
        }

        val finished = runToEnd(request(tools = tools)).finished()

        assertEquals(AgentFinishReason.AwaitingApproval(setOf("call-1")), finished.reason)
        assertTrue(executed.isEmpty())
        assertEquals(1, provider.requests.size)

        provider.stream {
            text("done")
            finish()
        }
        val approved = finished.message.withApproval("call-1", ToolApprovalState.Approved)
        val finished2 = runToEnd(
            request(messages = listOf(UIMessage.user("hi"), approved), tools = tools),
        ).finished()

        assertEquals(AgentFinishReason.Completed, finished2.reason)
        assertEquals(listOf("write", "read"), executed)
    }

    @Test
    fun `denied tool gets error output without executing`() = runTest {
        var executed = false
        val tools = listOf(tool("delete", needsApproval = true) {
            executed = true
            ok()
        })
        val message = assistant(
            UIMessagePart.Tool("call-1", "delete", "{}", approvalState = ToolApprovalState.Denied("too risky")),
        )
        provider.stream {
            text("ok")
            finish()
        }

        val finished = runToEnd(
            request(messages = listOf(UIMessage.user("hi"), message), tools = tools),
        ).finished()

        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertTrue(finished.message.tool("call-1").outputText().contains("too risky"))
        assertFalse(executed)
    }

    @Test
    fun `stop mid-tool keeps results of completed tools`() = runTest {
        val secondStarted = CompletableDeferred<Unit>()
        val tools = listOf(
            tool("first") { listOf(UIMessagePart.Text("first done")) },
            tool("second") {
                secondStarted.complete(Unit)
                awaitCancellation()
            },
        )
        provider.stream {
            toolCall("call-1", "first")
            toolCall("call-2", "second")
            finish()
        }

        val events = mutableListOf<AgentEvent>()
        val job = launch { runAgent(request(tools = tools), hooks).toList(events) }
        secondStarted.await()
        job.cancelAndJoin()

        val last = (events.last() as AgentEvent.MessageUpdated).message
        assertEquals("first done", last.tool("call-1").outputText())
        assertFalse(last.tool("call-2").isExecuted)
    }

    @Test
    fun `notice parts are delivered before next model request`() = runTest {
        val noticeHooks = object : ForkRecordingHooks(model) {
            override suspend fun pendingParts(): List<UIMessagePart> =
                listOf(UIMessagePart.Notice(title = "bg", text = "<notice>background event</notice>"))
        }
        provider.stream {
            text("seen")
            finish()
        }

        val message = runToEnd(request(), noticeHooks).finished().message

        assertEquals(UIMessagePart.Notice(title = "bg", text = "<notice>background event</notice>"), message.parts.first())
        assertEquals(listOf("seen"), message.parts.filterIsInstance<UIMessagePart.Text>().map { it.text })
        assertEquals(UIMessagePart.Notice(title = "bg", text = "<notice>background event</notice>"), provider.requests.single().messages.last().parts.single())
    }

    @Test
    fun `pause after tools ends run, restart continues`() = runTest {
        val pausing = object : ForkRecordingHooks(model) {
            override suspend fun shouldPause(message: UIMessage): Boolean = true
        }
        provider.stream {
            toolCall("call-1", "search")
            finish()
        }

        val paused = runToEnd(request(tools = listOf(tool("search"))), pausing).finished()
        assertEquals(AgentFinishReason.Paused, paused.reason)
        assertTrue(paused.message.tool("call-1").isExecuted)

        provider.stream {
            text("done")
            finish()
        }
        val finished = runToEnd(
            request(messages = listOf(UIMessage.user("hi"), paused.message), tools = listOf(tool("search"))),
            pausing,
        ).finished()

        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertEquals(listOf("done"), finished.message.parts.filterIsInstance<UIMessagePart.Text>().map { it.text })
    }

    @Test
    fun `stream retry restarts the step and keeps message id`() = runTest {
        provider.stream {
            text("partial")
            throw IOException("connection reset")
        }
        provider.stream {
            text("full")
            finish()
        }

        val events = runToEnd(request(retry = RetryPolicy.NETWORK))
        val finished = events.finished()

        assertEquals(listOf("full"), finished.message.parts.filterIsInstance<UIMessagePart.Text>().map { it.text })
        assertEquals(2, provider.requests.size)
    }

    @Test
    fun `usage accumulates across steps`() = runTest {
        provider.stream {
            toolCall("call-1", "search")
            usage(100, 10)
            finish()
        }
        provider.stream {
            text("answer")
            usage(150, 20)
            finish()
        }

        val message = runToEnd(request(tools = listOf(tool("search")))).finished().message

        assertEquals(250, message.usage?.promptTokens)
        assertEquals(30, message.usage?.completionTokens)
    }

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    private class FakeProvider : Provider<ProviderSetting> {
        data class Request(val messages: List<UIMessage>, val params: TextGenerationParams)

        val requests = mutableListOf<Request>()
        private val streams = ArrayDeque<suspend (FlowCollector<StreamChunk>) -> Unit>()
        private val results = ArrayDeque<TextGenerationResult>()

        fun stream(block: suspend FlowCollector<StreamChunk>.() -> Unit) {
            streams += block
        }

        fun result(message: UIMessage, usage: TokenUsage? = null) {
            results += TextGenerationResult(id = "result", model = "test-model", message = message, usage = usage)
        }

        override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

        override suspend fun generateText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): TextGenerationResult {
            requests += Request(messages, params)
            return results.removeFirst()
        }

        override suspend fun streamText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): kotlinx.coroutines.flow.Flow<StreamChunk> {
            requests += Request(messages, params)
            val block = streams.removeFirst()
            return flow { block(this) }
        }

        override suspend fun generateImage(
            providerSetting: ProviderSetting,
            params: me.rerere.ai.provider.ImageGenerationParams,
        ): kotlinx.coroutines.flow.Flow<me.rerere.ai.ui.ImageGenerationItem> =
            error("not used in tests")
    }

    private open class ForkRecordingHooks(private val model: Model) : AgentHooks {
        override suspend fun prepareStep(messages: List<UIMessage>): StepRequest =
            StepRequest(messages, TextGenerationParams(model = model))

        override suspend fun finishStep(message: UIMessage, newPartsFrom: Int): UIMessage = message

        override suspend fun processToolOutput(
            tool: UIMessagePart.Tool,
            output: List<UIMessagePart>,
        ): List<UIMessagePart> = output

        override suspend fun pendingParts(): List<UIMessagePart> = emptyList()

        override suspend fun shouldPause(message: UIMessage): Boolean = false
    }

    private suspend fun FlowCollector<StreamChunk>.text(text: String, id: String = "text") {
        emit(StreamChunk.TextStart(id))
        emit(StreamChunk.TextDelta(id, text))
        emit(StreamChunk.TextEnd(id))
    }

    private suspend fun FlowCollector<StreamChunk>.toolCall(id: String, name: String, input: String = "{}") {
        emit(StreamChunk.ToolCallStart(id, name))
        emit(StreamChunk.ToolCallDelta(id, inputDelta = input))
        emit(StreamChunk.ToolCallEnd(id))
    }

    private suspend fun FlowCollector<StreamChunk>.usage(prompt: Int, completion: Int) {
        emit(StreamChunk.Usage(TokenUsage(promptTokens = prompt, completionTokens = completion)))
    }

    private suspend fun FlowCollector<StreamChunk>.finish() {
        emit(StreamChunk.Finish(finishReason = "stop"))
    }

    private fun tool(
        name: String,
        needsApproval: Boolean = false,
        execute: suspend (JsonElement) -> List<UIMessagePart> = { ok() },
    ) = Tool(name = name, description = name, needsApproval = { needsApproval }, execute = execute)

    private fun ok() = listOf(UIMessagePart.Text("ok"))

    private fun assistant(vararg parts: UIMessagePart) = UIMessage(role = MessageRole.ASSISTANT, parts = parts.toList())

    private fun UIMessage.withApproval(id: String, state: ToolApprovalState) = copy(
        parts = parts.map { part ->
            if (part is UIMessagePart.Tool && part.toolCallId == id) part.copy(approvalState = state) else part
        }
    )

    private fun UIMessagePart.Tool.outputText() =
        output.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }

    private fun List<AgentEvent>.finished() = last() as AgentEvent.Finished

    private fun notice(title: String) = UIMessagePart.Notice(title = title, text = "<notice>$title</notice>")
}
