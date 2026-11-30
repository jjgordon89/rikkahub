package me.rerere.rikkahub.data.memory

import java.time.YearMonth
import java.time.ZoneId
import java.time.Instant as JavaInstant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.AssistantMemory

/**
 * R9 — automatic memory, pure core. The consolidation model reads only NEW chat text and
 * proposes small edits to the memories that already exist. Everything here is bounded:
 * a run can never send more than [MAX_TRANSCRIPT_CHARS] of transcript or change more than a
 * handful of rows, and a month can never spend more than the budget.
 *
 * What is read: the text the user typed and the text the assistant wrote. Tool outputs
 * (web pages, files, SMS, notifications) are never read, so untrusted content cannot plant
 * a memory directly. Event notices are not text parts and are skipped too.
 */
object MemoryConsolidation {
    const val MAX_CONVERSATIONS_PER_RUN = 8
    const val MAX_SCANNED_CONVERSATIONS = 30
    const val MAX_TRANSCRIPT_CHARS = 60_000
    const val USER_MESSAGE_CHARS = 8_000
    const val ASSISTANT_MESSAGE_CHARS = 2_000
    const val PENDING_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_ADDS = 5
    const val MAX_UPDATES = 5
    const val MAX_DELETES = 5
    const val MAX_MEMORY_CHARS = 500

    fun UIMessage.timeMillis(zone: TimeZone = TimeZone.currentSystemDefault()): Long =
        createdAt.toInstant(zone).toEpochMilliseconds()

    private fun UIMessage.chatText(): String =
        parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }.trim()

    /**
     * Messages not yet consolidated: user or assistant text, newer than [since], inside the
     * pending window. Older unconsolidated text is skipped on purpose (stale context).
     */
    fun pendingMessages(
        messages: List<UIMessage>,
        since: Long,
        now: Long,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<UIMessage> {
        val floor = maxOf(since, now - PENDING_WINDOW_MS)
        return messages.filter { message ->
            (message.role == MessageRole.USER || message.role == MessageRole.ASSISTANT) &&
                message.timeMillis(zone) > floor &&
                message.chatText().isNotEmpty()
        }
    }

    data class PendingConversation(val id: String, val title: String, val messages: List<UIMessage>)

    data class Transcript(
        val text: String,
        /** Conversation id → newest message time actually included. Only these advance. */
        val includedUntil: Map<String, Long>,
    )

    fun buildTranscript(
        conversations: List<PendingConversation>,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): Transcript {
        val out = StringBuilder()
        val included = LinkedHashMap<String, Long>()
        for (conversation in conversations.take(MAX_CONVERSATIONS_PER_RUN)) {
            if (conversation.messages.isEmpty()) continue
            val block = StringBuilder("## Conversation: ${conversation.title.take(80)}\n")
            var newest = Long.MIN_VALUE
            for (message in conversation.messages) {
                val limit = if (message.role == MessageRole.USER) USER_MESSAGE_CHARS else ASSISTANT_MESSAGE_CHARS
                val label = if (message.role == MessageRole.USER) "User" else "Assistant"
                val line = "[$label]: ${message.chatText().take(limit)}\n"
                if (out.length + block.length + line.length > MAX_TRANSCRIPT_CHARS) break
                block.append(line)
                newest = maxOf(newest, message.timeMillis(zone))
            }
            if (newest == Long.MIN_VALUE) break // not even one message fit; stop the run here
            out.append(block).append('\n')
            included[conversation.id] = newest
        }
        return Transcript(out.toString().trimEnd(), included)
    }

    fun systemPrompt(existing: List<AssistantMemory>): String = buildString {
        appendLine("You maintain a short list of durable facts about the user for a personal assistant.")
        appendLine("Read the new conversation text and decide what, if anything, should change.")
        appendLine()
        appendLine("Keep only durable, useful facts: preferences, recurring context, long-lived plans,")
        appendLine("names the user wants remembered. Do NOT store: one-off tasks, things the assistant said")
        appendLine("about itself, secrets, passwords, keys, tokens, ID or card numbers, or anything the user")
        appendLine("asked to forget. Prefer updating an existing memory over adding a near-duplicate.")
        appendLine("Delete a memory only when the conversation clearly makes it false or the user asks.")
        appendLine("Each memory is one sentence, under $MAX_MEMORY_CHARS characters.")
        appendLine()
        appendLine("Existing memories (id: text):")
        if (existing.isEmpty()) appendLine("(none)")
        existing.forEach { appendLine("${it.id}: ${it.content}") }
        appendLine()
        appendLine("Reply with ONLY this JSON object, no prose:")
        appendLine("""{"add": ["..."], "update": [{"id": 1, "content": "..."}], "delete": [2]}""")
        append("""Use {"add": [], "update": [], "delete": []} when nothing should change.""")
    }

    @Serializable
    data class UpdateEdit(val id: Int, val content: String)

    @Serializable
    data class Edits(
        val add: List<String> = emptyList(),
        val update: List<UpdateEdit> = emptyList(),
        val delete: List<Int> = emptyList(),
    ) {
        val isEmpty: Boolean get() = add.isEmpty() && update.isEmpty() && delete.isEmpty()
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Extract the first JSON object from the model's reply. Null when there is none. */
    fun parseEdits(reply: String): Edits? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.decodeFromString<Edits>(reply.substring(start, end + 1)) }.getOrNull()
    }

    data class Validated(val edits: Edits, val rejected: Int)

    /**
     * Keep only edits that are safe to apply: ids that exist in this scope, no id both updated
     * and deleted, trimmed non-empty text under the length cap, no duplicate of an existing
     * memory, at most a few of each kind, and nothing [guard] refuses (PII / credentials).
     */
    fun validate(
        edits: Edits,
        existing: List<AssistantMemory>,
        guard: (String) -> String?,
    ): Validated {
        var rejected = 0
        val ids = existing.map { it.id }.toSet()
        val known = existing.map { it.content.trim().lowercase() }.toMutableSet()
        fun clean(text: String): String? {
            val t = text.trim()
            if (t.isEmpty() || t.length > MAX_MEMORY_CHARS || guard(t) != null) return null
            return t
        }

        val delete = edits.delete.distinct().filter { it in ids }.take(MAX_DELETES)
        rejected += edits.delete.distinct().size - delete.size

        val update = edits.update.distinctBy { it.id }.mapNotNull { edit ->
            val text = clean(edit.content)
            if (edit.id !in ids || edit.id in delete || text == null) {
                rejected++
                null
            } else {
                UpdateEdit(edit.id, text)
            }
        }.take(MAX_UPDATES)

        val add = edits.add.mapNotNull { raw ->
            val text = clean(raw)
            if (text == null || !known.add(text.lowercase())) {
                rejected++
                null
            } else {
                text
            }
        }.take(MAX_ADDS)

        return Validated(Edits(add, update, delete), rejected)
    }
}

/** Key–value storage for [MemoryBudget], so the accounting is testable without Android. */
interface BudgetStore {
    fun get(key: String): Long
    fun put(key: String, value: Long)
}

/**
 * Monthly token cap for automatic memory, across all assistants. Usage is the provider's
 * reported total for each consolidation call; a call whose usage is unknown is charged at an
 * estimate so an un-metered provider cannot run unbounded.
 */
class MemoryBudget(
    private val store: BudgetStore,
    private val clock: () -> Long = System::currentTimeMillis,
    val monthlyLimit: Long = DEFAULT_MONTHLY_TOKENS,
) {
    private fun key(): String =
        "used_" + YearMonth.from(JavaInstant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()))

    fun used(): Long = store.get(key())

    fun canSpend(): Boolean = used() < monthlyLimit

    fun record(tokens: Long) {
        store.put(key(), used() + tokens.coerceAtLeast(0))
    }

    companion object {
        const val DEFAULT_MONTHLY_TOKENS = 200_000L
    }
}
