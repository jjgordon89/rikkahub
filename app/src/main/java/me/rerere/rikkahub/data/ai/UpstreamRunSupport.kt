package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.security.SecretInputRedactor

/*
 * R17: the parts of the legacy GenerationLoop's tool handling that UpstreamAgentRunner needs,
 * kept free of Android types so they can be unit-tested.
 */

private const val MAX_LOOP_GUARD_TRIPS = 6
private const val MAX_FAILURE_DETAIL_CHARS = 500

/** Per-turn loop-guard bookkeeping. One instance per run; tools execute sequentially. */
internal class UpstreamRunState(initialMessages: List<UIMessage>) {
    private val calls: MutableList<PriorToolCall> = initialMessages
        .drop(initialMessages.indexOfLast { it.role == MessageRole.USER } + 1)
        .flatMap { message ->
            val epochMs = (message.finishedAt ?: message.createdAt)
                .toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            message.getTools()
                .filter { it.isExecuted }
                .map { PriorToolCall(it.toolName, signature(it.toolName, it.input), epochMs) }
        }
        .toMutableList()
    private var trips = 0
    private val counted = initialMessages.flatMap { it.getTools() }
        .filter { it.isExecuted }
        .mapTo(HashSet()) { it.toolCallId }

    /** Denied and answered calls never reach the executor, so they are counted from updates. */
    fun observe(message: UIMessage, nowMs: Long) {
        message.getTools()
            .filter {
                it.isExecuted &&
                    (it.approvalState is ToolApprovalState.Denied || it.approvalState is ToolApprovalState.Answered)
            }
            .filter { counted.add(it.toolCallId) }
            .forEach { record(it.toolName, it.input, nowMs) }
    }

    fun checkLoop(toolName: String, input: String, nowMs: Long): LoopGuardDecision =
        LoopGuard.evaluate(calls, toolName, signature(toolName, input), nowMs)
            .also { if (it.block) trips++ }

    fun record(toolName: String, input: String, nowMs: Long) {
        calls += PriorToolCall(toolName, signature(toolName, input), nowMs)
    }

    fun shouldForceEnd(elapsedMs: Long, budgetMs: Long): Boolean =
        elapsedMs > budgetMs || trips >= MAX_LOOP_GUARD_TRIPS

    // Re-encoded so that the model's raw JSON and the runner's re-serialised args compare equal.
    private fun signature(toolName: String, input: String): String {
        val normalized = runCatching { Json.parseToJsonElement(input).toString() }.getOrDefault(input)
        return "$toolName::$normalized"
    }
}

/**
 * R15: strips typed credentials from calls that already ran. Calls still waiting to run keep
 * their input. Returns the same instance when nothing changed.
 */
internal fun redactExecutedToolInputs(message: UIMessage): UIMessage {
    var changed = false
    val parts = message.parts.map { part ->
        if (part !is UIMessagePart.Tool || !part.isExecuted) return@map part
        val redacted = SecretInputRedactor.redact(part.input)
        if (redacted == part.input) return@map part
        changed = true
        part.copy(input = redacted)
    }
    return if (changed) message.copy(parts = parts) else message
}

internal fun processUpstreamToolOutput(
    output: List<UIMessagePart>,
    truncate: (List<UIMessagePart>) -> List<UIMessagePart>,
): List<UIMessagePart> = truncate(normalizeEmptyToolOutput(output))

/** A throwing tool yields a short `tool_failed` envelope instead of a stack trace. */
internal suspend fun runToolWithEnvelope(
    execute: suspend () -> List<UIMessagePart>,
): List<UIMessagePart> = try {
    execute()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    listOf(
        UIMessagePart.Text(
            buildJsonObject {
                put("error", "tool_failed")
                put("detail", (e.message ?: e.javaClass.simpleName).take(MAX_FAILURE_DETAIL_CHARS))
                put("exception", e.javaClass.simpleName)
            }.toString()
        )
    )
}
