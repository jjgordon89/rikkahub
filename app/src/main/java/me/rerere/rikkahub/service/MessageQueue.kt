package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.localFileUrls
import kotlin.uuid.Uuid

data class QueuedMessage(
    val id: Uuid = Uuid.random(),
    val parts: List<UIMessagePart>,
    val answer: Boolean = true,
    val isEditing: Boolean = false,
    // Optional in-memory observer; null result means the queued message was withdrawn.
    val reply: CompletableDeferred<String?>? = null,
    // R12: the surface that sent it; pinned when its turn starts. Null keeps the current pin.
    val origin: me.rerere.rikkahub.data.ai.tools.ToolCallOrigin? = null,
)

/**
 * R14: a runtime event waiting to reach the model. [key] names the source, so a later
 * event from the same source replaces it in place and the source can withdraw it.
 */
data class QueuedNotice(
    val id: Uuid = Uuid.random(),
    val key: String,
    val notice: UIMessagePart.Notice,
)

data class MessageQueueState(
    val messages: List<QueuedMessage> = emptyList(),
    val paused: Boolean = false,
    val notices: List<QueuedNotice> = emptyList(),
)

internal fun unreferencedQueuedAttachmentUrls(
    previous: QueuedMessage,
    conversations: List<Conversation>,
    pendingMessages: List<QueuedMessage>,
): Set<String> {
    val retainedParts = conversations.flatMap { conversation ->
        conversation.messageNodes.flatMap { node -> node.messages.flatMap { it.parts } }
    } + pendingMessages.flatMap { it.parts }
    return previous.parts.localFileUrls() - retainedParts.localFileUrls()
}

/** Pending input is kept outside conversation history until dispatched. */
class MessageQueuePausedException : IllegalStateException()

class MessageQueue {
    private val mutableState = MutableStateFlow(MessageQueueState())
    val state = mutableState.asStateFlow()

    @Synchronized
    fun enqueue(
        parts: List<UIMessagePart>,
        answer: Boolean = true,
        reply: CompletableDeferred<String?>? = null,
        origin: me.rerere.rikkahub.data.ai.tools.ToolCallOrigin? = null,
    ) {
        if (parts.isEmptyInputMessage()) {
            reply?.complete(null)
            return
        }
        mutableState.value = state.value.copy(
            messages = state.value.messages + QueuedMessage(
                parts = parts.toList(),
                answer = answer,
                reply = reply,
                origin = origin,
            ),
        )
    }

    /** Queue a notice; an unsent notice with the same [key] is replaced in place. */
    @Synchronized
    fun post(key: String, notice: UIMessagePart.Notice) {
        val notices = state.value.notices
        val index = notices.indexOfFirst { it.key == key }
        mutableState.value = state.value.copy(
            notices = if (index == -1) {
                notices + QueuedNotice(key = key, notice = notice)
            } else {
                notices.toMutableList().apply { set(index, get(index).copy(notice = notice)) }
            },
        )
    }

    /** Drop an unsent notice. Notices already delivered are part of history and stay. */
    @Synchronized
    fun withdraw(key: String) {
        mutableState.value = state.value.copy(notices = state.value.notices.filterNot { it.key == key })
    }

    /**
     * Take every waiting notice, in arrival order. Not blocked by [pause]: pause stops new
     * turns from starting, but a turn already running should still hear about events.
     */
    @Synchronized
    fun takeNotices(): List<UIMessagePart.Notice> {
        val notices = state.value.notices
        if (notices.isEmpty()) return emptyList()
        mutableState.value = state.value.copy(notices = emptyList())
        return notices.map { it.notice }
    }

    /** True when only notices are waiting and a notice-only turn may start. */
    @Synchronized
    fun shouldStartNoticeTurn(): Boolean {
        val current = state.value
        return !current.paused && current.notices.isNotEmpty() &&
            current.messages.none { !it.isEditing }
    }

    @Synchronized
    fun takeNext(): QueuedMessage? {
        val current = state.value
        if (current.paused) return null
        val next = current.messages.firstOrNull()?.takeUnless { it.isEditing } ?: return null
        mutableState.value = current.copy(messages = current.messages.drop(1))
        return next
    }

    @Synchronized
    fun remove(id: Uuid): QueuedMessage? {
        val removed = state.value.messages.find { it.id == id } ?: return null
        mutableState.value =
            state.value.copy(messages = state.value.messages.filterNot { it.id == id })
        removed.reply?.complete(null)
        return removed
    }

    @Synchronized
    fun beginEdit(id: Uuid): QueuedMessage? {
        val message = state.value.messages.find { it.id == id && !it.isEditing } ?: return null
        mutableState.value = state.value.copy(
            messages = state.value.messages.map { if (it.id == id) it.copy(isEditing = true) else it },
        )
        return message
    }

    @Synchronized
    fun finishEdit(id: Uuid, parts: List<UIMessagePart>? = null): QueuedMessage? {
        if (parts != null && parts.isEmptyInputMessage()) return null
        val previous = state.value.messages.find { it.id == id } ?: return null
        mutableState.value = state.value.copy(
            messages = state.value.messages.map {
                if (it.id == id) it.copy(
                    parts = parts?.toList() ?: it.parts,
                    isEditing = false
                ) else it
            },
        )
        // 取消编辑只释放占位，不能清理原附件。
        return previous.takeIf { parts != null }
    }

    @Synchronized
    fun pause() {
        mutableState.value = state.value.copy(paused = true)
        state.value.messages.forEach { it.reply?.completeExceptionally(MessageQueuePausedException()) }
    }

    fun failReplyWaiters(message: String) {
        state.value.messages.forEach {
            it.reply?.completeExceptionally(IllegalStateException(message))
        }
    }

    @Synchronized
    fun resume() {
        mutableState.value = state.value.copy(paused = false)
    }
}
