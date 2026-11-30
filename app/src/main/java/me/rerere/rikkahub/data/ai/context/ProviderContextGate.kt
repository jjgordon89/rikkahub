package me.rerere.rikkahub.data.ai.context

import java.util.ArrayDeque
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.ContextBudgetPlanner

/**
 * Plan R11 — make a provider request fit the context window by pruning the PROVIDER COPY
 * of history, never the persisted conversation. Invariants (each has a test):
 *
 *  1. Persisted messages are untouched: the gate only returns a new list.
 *  2. Leading system messages and anything before the first user message are protected.
 *  3. The oldest turn is protected. A compaction summary is always the first user message
 *     of a compacted request, so this keeps the summary whenever one exists.
 *  4. The active turn (last user message to the end) is protected.
 *  5. Only whole turns are removed. A tool call and its result live in the same
 *     `UIMessagePart.Tool`, so turn-atomic removal can never orphan half an exchange.
 *  6. Every change is recorded in a [ProviderContextGateTrace]. Counts only, no text.
 *  7. If the protected part alone does not fit, [ProviderContextOverflowException] is thrown.
 *     Its message matches the existing context-limit markers, so ChatService's
 *     compact-and-retry path takes over.
 *
 * Steps, least lossy first: if an explicit `maxTokens` can shrink (down to a floor) to make
 * room, only clamp it; otherwise drop historical reasoning, then remove completed turns oldest
 * first (after the protected first turn), clamping output at the end if still needed.
 */
data class ProviderContextGateTrace(
    val budgetTokens: Int,
    val estimatedBefore: Int,
    val estimatedAfter: Int,
    val reasoningPartsDropped: Int = 0,
    val turnsRemoved: Int = 0,
    val messagesRemoved: Int = 0,
    val maxTokensClampedFrom: Int? = null,
    val maxTokensClampedTo: Int? = null,
    val overflow: Boolean = false,
) {
    val changed: Boolean
        get() = reasoningPartsDropped > 0 || turnsRemoved > 0 || maxTokensClampedTo != null
}

class ProviderContextOverflowException(trace: ProviderContextGateTrace) : IllegalStateException(
    "maximum context length exceeded: the protected part of this request needs about " +
        "${trace.estimatedAfter} tokens but only ${trace.budgetTokens} fit after reserving output",
)

data class ProviderContextGateResult(
    val messages: List<UIMessage>,
    val maxTokens: Int?,
    val trace: ProviderContextGateTrace,
)

object ProviderContextGate {
    private const val DEFAULT_OUTPUT_RESERVE_MAX = 8_192
    private const val MIN_OUTPUT_TOKENS = 256

    fun apply(
        messages: List<UIMessage>,
        contextLength: Int?,
        maxTokens: Int?,
        tools: List<Tool> = emptyList(),
    ): ProviderContextGateResult {
        if (contextLength == null || contextLength <= 0) {
            return ProviderContextGateResult(messages, maxTokens, ProviderContextGateTrace(0, 0, 0))
        }
        val reserve = maxTokens ?: minOf(contextLength / 8, DEFAULT_OUTPUT_RESERVE_MAX)
        val toolTokens = tools.sumOf { tool ->
            (tool.name.length + tool.description.length + (tool.parameters()?.toString()?.length ?: 0)) / 3
        }
        val budget = (contextLength - reserve - toolTokens).coerceAtLeast(1)
        // With an explicit maxTokens, a smaller reply is preferred over losing history:
        // input may grow into the output reserve down to this floor, and maxTokens is clamped.
        val minReserve = minOf(reserve, maxOf(MIN_OUTPUT_TOKENS, contextLength / 16))
        val clampBudget = if (maxTokens != null) (contextLength - minReserve - toolTokens).coerceAtLeast(1) else budget
        val before = estimate(messages)
        if (before <= budget) {
            return ProviderContextGateResult(messages, maxTokens, ProviderContextGateTrace(budget, before, before))
        }
        if (before <= clampBudget) {
            val clamped = contextLength - toolTokens - before
            return ProviderContextGateResult(
                messages,
                clamped,
                ProviderContextGateTrace(
                    budgetTokens = budget,
                    estimatedBefore = before,
                    estimatedAfter = before,
                    maxTokensClampedFrom = maxTokens,
                    maxTokensClampedTo = clamped,
                ),
            )
        }

        val activeStart = messages.indexOfLast { it.role == MessageRole.USER }.let { if (it < 0) messages.size else it }

        // Step 1: historical reasoning. Kept in the active turn, where providers that sign
        // thinking blocks need it to continue a tool loop.
        var reasoningDropped = 0
        var working = messages.mapIndexed { index, message ->
            if (index >= activeStart || message.role != MessageRole.ASSISTANT) return@mapIndexed message
            val kept = message.parts.filter { it !is UIMessagePart.Reasoning }
            // Never leave an empty assistant message; providers reject it.
            if (kept.isEmpty() || kept.size == message.parts.size) return@mapIndexed message
            reasoningDropped += message.parts.size - kept.size
            message.copy(parts = kept)
        }
        var after = estimate(working)

        // Step 2: whole completed turns, oldest first, after the protected first turn.
        var turnsRemoved = 0
        var messagesRemoved = 0
        if (after > budget) {
            val userIndices = working.indices.filter { working[it].role == MessageRole.USER }
            // Turns strictly between the first (protected) turn and the active turn.
            val removable = userIndices.zipWithNext().drop(1)
                .filter { (_, end) -> end <= activeStart }
                .map { (start, end) -> start until end }
            val drop = HashSet<Int>()
            for (turn in removable) {
                if (after <= budget) break
                after -= turn.sumOf { ContextBudgetPlanner.estimateMessageTokens(working[it]) }.toInt()
                drop += turn
                turnsRemoved++
                messagesRemoved += turn.count()
            }
            working = working.filterIndexed { index, _ -> index !in drop }
            after = estimate(working)
        }

        if (after > clampBudget) {
            val trace = ProviderContextGateTrace(
                budgetTokens = budget,
                estimatedBefore = before,
                estimatedAfter = after,
                reasoningPartsDropped = reasoningDropped,
                turnsRemoved = turnsRemoved,
                messagesRemoved = messagesRemoved,
                overflow = true,
            )
            ProviderContextGateLog.record(trace)
            throw ProviderContextOverflowException(trace)
        }

        // Step 3: if pruning to the full reserve was not enough but the input fits above the
        // output floor, clamp output so input + output stays inside the window.
        val room = contextLength - toolTokens - after
        val clamped = if (maxTokens != null && maxTokens > room) room else maxTokens
        val trace = ProviderContextGateTrace(
            budgetTokens = budget,
            estimatedBefore = before,
            estimatedAfter = after,
            reasoningPartsDropped = reasoningDropped,
            turnsRemoved = turnsRemoved,
            messagesRemoved = messagesRemoved,
            maxTokensClampedFrom = if (clamped != maxTokens) maxTokens else null,
            maxTokensClampedTo = if (clamped != maxTokens) clamped else null,
        )
        return ProviderContextGateResult(working, clamped, trace)
    }

    private fun estimate(messages: List<UIMessage>): Int = ContextBudgetPlanner.estimateContextTokens(messages)
}

/** Last traces, in memory only. Read by the Doctor. */
object ProviderContextGateLog {
    private const val CAPACITY = 32
    private val traces = ArrayDeque<ProviderContextGateTrace>()

    @Synchronized
    fun record(trace: ProviderContextGateTrace) {
        if (traces.size >= CAPACITY) traces.removeFirst()
        traces.addLast(trace)
    }

    @Synchronized
    fun snapshot(): List<ProviderContextGateTrace> = traces.toList()
}
