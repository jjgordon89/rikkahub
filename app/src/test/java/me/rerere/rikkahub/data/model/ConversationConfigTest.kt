package me.rerere.rikkahub.data.model

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.uuid.Uuid

class ConversationConfigTest {
    @Test
    fun `editing the stored assistant does not move a pinned conversation model`() {
        val modelA = Model(id = Uuid.random(), modelId = "a", displayName = "A")
        val modelB = Model(id = Uuid.random(), modelId = "b", displayName = "B")
        val assistant = Assistant(id = Uuid.random(), chatModelId = modelA.id, enableWebSearch = true)
        val settings = settings(assistant, modelA, modelB)
        val bound = Conversation.ofId(Uuid.random(), assistant.id).bindConfig(settings)
        val edited = settings.copy(
            assistants = listOf(assistant.copy(chatModelId = modelB.id, enableWebSearch = false)),
        )
        assertEquals(modelA.id, edited.getChatModelOf(bound)?.id)
        assertEquals(true, edited.getAssistantOf(bound).enableWebSearch)
        assertNotEquals(modelB.id, edited.getChatModelOf(bound)?.id)
    }

    @Test
    fun `unpinned conversation follows the assistant`() {
        val modelA = Model(id = Uuid.random(), modelId = "a", displayName = "A")
        val modelB = Model(id = Uuid.random(), modelId = "b", displayName = "B")
        val assistant = Assistant(id = Uuid.random(), chatModelId = modelA.id)
        val conversation = Conversation.ofId(Uuid.random(), assistant.id)
        val edited = settings(assistant.copy(chatModelId = modelB.id), modelA, modelB)
        assertEquals(modelB.id, edited.getChatModelOf(conversation)?.id)
    }

    @Test
    fun `chat page model change stays on the pinned conversation`() {
        val modelA = Model(id = Uuid.random(), modelId = "a", displayName = "A")
        val modelB = Model(id = Uuid.random(), modelId = "b", displayName = "B")
        val assistant = Assistant(id = Uuid.random(), chatModelId = modelA.id)
        val settings = settings(assistant, modelA, modelB)
        val bound = Conversation.ofId(Uuid.random(), assistant.id).bindConfig(settings)
        val updated = settings.getAssistantOf(bound).copy(chatModelId = modelB.id)
        val next = bound.withAssistantUpdate(updated, settings)
        assertEquals(modelA.id, settings.getChatModelOf(bound)?.id)
        assertEquals(modelB.id, next.config?.chatModelId)
        assertEquals(modelA.id, assistant.chatModelId)
    }

    private fun settings(assistant: Assistant, vararg models: Model) = Settings.dummy().copy(
        assistantId = assistant.id,
        assistants = listOf(assistant),
        providers = listOf(ProviderSetting.OpenAI(name = "test", models = models.toList())),
    )
}
