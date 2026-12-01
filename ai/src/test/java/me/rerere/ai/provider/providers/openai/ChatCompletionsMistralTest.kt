package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Port of upstream d3ef8174b. With reasoning on, Mistral's content is a list of blocks, and history
 * reasoning must go back as a thinking block: it rejects `reasoning_content` with a 422.
 * https://docs.mistral.ai/capabilities/reasoning
 */
class ChatCompletionsMistralTest {
    private val api = ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default())

    private val history = listOf(
        UIMessage.user("Question"),
        UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(UIMessagePart.Reasoning(reasoning = "thinking"), UIMessagePart.Text("Answer")),
        ),
        UIMessage.user("Follow up"),
    )

    private fun assistantSentTo(baseUrl: String, messages: List<UIMessage> = history): JsonObject {
        val method = ChatCompletionsAPI::class.java.getDeclaredMethod(
            "buildChatCompletionRequest",
            List::class.java,
            TextGenerationParams::class.java,
            ProviderSetting.OpenAI::class.java,
            Boolean::class.javaPrimitiveType,
        )
        method.isAccessible = true
        val body = method.invoke(
            api,
            messages,
            TextGenerationParams(model = Model(modelId = "magistral-medium")),
            ProviderSetting.OpenAI(baseUrl = baseUrl),
            true,
        ) as JsonObject
        return body["messages"]!!.jsonArray.map { it.jsonObject }
            .first { it["role"]?.jsonPrimitive?.content == "assistant" }
    }

    @Test
    fun `mistral replays reasoning as a thinking block`() {
        val assistant = assistantSentTo("https://api.mistral.ai/v1")

        assertFalse(assistant.containsKey("reasoning_content"))
        val content = assistant["content"] as JsonArray
        assertEquals(2, content.size)
        val thinking = content[0].jsonObject
        assertEquals("thinking", thinking["type"]?.jsonPrimitive?.content)
        val inner = thinking["thinking"]!!.jsonArray.single().jsonObject
        assertEquals("text", inner["type"]?.jsonPrimitive?.content)
        assertEquals("thinking", inner["text"]?.jsonPrimitive?.content)
        assertEquals("Answer", content[1].jsonObject["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun `mistral without reasoning keeps plain string content`() {
        val assistant = assistantSentTo(
            "https://api.mistral.ai/v1",
            listOf(UIMessage.user("Question"), UIMessage.assistant("Answer"), UIMessage.user("More")),
        )

        assertEquals(JsonPrimitive("Answer"), assistant["content"])
    }

    @Test
    fun `other hosts keep reasoning_content`() {
        val assistant = assistantSentTo("https://api.deepseek.com/v1")

        assertEquals("thinking", assistant["reasoning_content"]?.jsonPrimitive?.content)
        assertEquals(JsonPrimitive("Answer"), assistant["content"])
    }

    @Test
    fun `stream keeps the first answer text in the transition frame`() {
        val decoder = ChatCompletionsStreamDecoder()
        val lines = listOf(
            """{"id":"r1","choices":[{"index":0,"delta":{"role":"assistant","content":[{"type":"thinking","thinking":[{"type":"text","text":"17 * 23"}]}]},"finish_reason":null}]}""",
            """{"id":"r1","choices":[{"index":0,"delta":{"content":[{"type":"thinking","thinking":[{"type":"text","text":" = 391."}],"closed":true},{"type":"text","text":"The answer"}]},"finish_reason":null}]}""",
            """{"id":"r1","choices":[{"index":0,"delta":{"content":" is 391."},"finish_reason":"stop"}]}""",
        )
        val chunks = lines.flatMap { decoder.accept(SseEvent(data = it)).chunks }

        assertEquals(
            "17 * 23 = 391.",
            chunks.filterIsInstance<StreamChunk.ReasoningDelta>().joinToString("") { it.text },
        )
        assertEquals(
            "The answer is 391.",
            chunks.filterIsInstance<StreamChunk.TextDelta>().joinToString("") { it.text },
        )
    }

    @Test
    fun `non streaming response joins every thinking block`() {
        val method = ChatCompletionsAPI::class.java.getDeclaredMethod("parseMessage", JsonObject::class.java)
        method.isAccessible = true
        val payload = json.parseToJsonElement(
            """{"role":"assistant","content":[{"type":"thinking","thinking":[{"type":"text","text":"think "},{"type":"text","text":"more"}]},{"type":"text","text":"Answer"}]}"""
        ).jsonObject

        val parsed = method.invoke(api, payload) as UIMessage

        assertEquals("think more", parsed.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
        assertEquals("Answer", parsed.parts.filterIsInstance<UIMessagePart.Text>().single().text)
    }
}
