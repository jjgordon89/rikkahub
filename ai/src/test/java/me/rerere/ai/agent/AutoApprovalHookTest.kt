package me.rerere.ai.agent

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoApprovalHookTest {
    private val model = Model(modelId = "test-model")
    private var executed = 0
    private val asked = mutableListOf<String>()

    private suspend fun run(autoApproved: Boolean, needsApproval: Boolean = true): AgentEvent.Finished {
        val tool = Tool(name = "write", description = "write", needsApproval = { needsApproval }, execute = {
            executed++
            listOf(UIMessagePart.Text("ok"))
        })
        val hooks = object : AgentHooks {
            override suspend fun prepareStep(messages: List<UIMessage>) =
                StepRequest(messages, TextGenerationParams(model = model))

            override suspend fun isAutoApproved(toolName: String): Boolean {
                asked += toolName
                return autoApproved
            }
        }
        val pending = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(UIMessagePart.Tool(toolCallId = "c1", toolName = "write", input = "{}", output = emptyList())),
        )
        val request = AgentRequest(
            provider = TextOnlyProvider(),
            providerSetting = ProviderSetting.OpenAI(),
            messages = listOf(UIMessage.user("hi"), pending),
            tools = listOf(tool),
        )
        return runAgent(request, hooks).toList().last() as AgentEvent.Finished
    }

    @Test
    fun `auto approved tool runs without pausing`() = runTest {
        val finished = run(autoApproved = true)
        assertEquals(AgentFinishReason.Completed, finished.reason)
        assertEquals(1, executed)
    }

    @Test
    fun `tool that is not auto approved waits`() = runTest {
        val finished = run(autoApproved = false)
        assertTrue(finished.reason is AgentFinishReason.AwaitingApproval)
        assertEquals(0, executed)
        assertEquals(ToolApprovalState.Pending, finished.message.getTools().single().approvalState)
        assertEquals(listOf("write"), asked)
    }

    @Test
    fun `tools without approval do not consult the hook`() = runTest {
        run(autoApproved = false, needsApproval = false)
        assertEquals(emptyList<String>(), asked)
        assertEquals(1, executed)
    }

    private class TextOnlyProvider : Provider<ProviderSetting> {
        override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

        override suspend fun generateText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): TextGenerationResult = error("not used")

        override suspend fun streamText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ) = flow {
            emit(StreamChunk.TextStart("t"))
            emit(StreamChunk.TextDelta("t", "done"))
            emit(StreamChunk.TextEnd("t"))
            emit(StreamChunk.Finish(finishReason = "stop"))
        }

        override suspend fun generateImage(providerSetting: ProviderSetting, params: ImageGenerationParams) =
            error("not used")
    }
}
