package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentFinishReason
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.RetryAttempt
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.HardlineCommandGuard
import me.rerere.rikkahub.data.ai.tools.OriginPolicy
import me.rerere.rikkahub.data.ai.tools.ToolCallOrigin
import me.rerere.rikkahub.data.ai.tools.UntrustedTaint
import me.rerere.rikkahub.data.safety.EmergencyStopGate
import me.rerere.rikkahub.data.safety.SelfPreservationPolicy
import kotlin.uuid.Uuid

internal sealed interface UpstreamEvent {
    data class Messages(val messages: List<UIMessage>) : UpstreamEvent
    data class Retrying(val attempt: RetryAttempt) : UpstreamEvent
}

/** Everything the driver needs from the Android side. */
internal class UpstreamCallbacks(
    val prepareStep: suspend (List<UIMessage>) -> StepRequest,
    val finishStep: suspend (message: UIMessage, newPartsFrom: Int) -> UIMessage = { message, _ -> message },
    val truncate: (toolCallId: String, output: List<UIMessagePart>) -> List<UIMessagePart> = { _, output -> output },
    val takeNotices: () -> List<UIMessagePart> = { emptyList() },
    val isToolAutoApproved: suspend (String) -> Boolean = { false },
    val onAfterToolExecution: suspend (List<UIMessage>) -> List<UIMessage>? = { null },
)

/**
 * R17: runs the generic [runAgent] loop with the fork's tool safety, loop guard, redaction and
 * compaction behaviour. Free of Android types so it can be driven from unit tests.
 * [request] carries the unwrapped tools and the raw conversation messages.
 */
internal fun driveUpstreamAgent(
    request: AgentRequest,
    callbacks: UpstreamCallbacks,
    conversationId: Uuid?,
    toolOrigin: ToolCallOrigin,
    turnBudgetMs: Long,
    clock: () -> Long,
): Flow<UpstreamEvent> = flow {
    val turnStartMs = clock()
    val runState = UpstreamRunState(request.messages)
    var compactedMessages: List<UIMessage>? = null

    val wrappedTools = request.tools.map { tool ->
        tool.copy(execute = { args ->
            executeGuarded(tool, args, runState, conversationId, toolOrigin, turnBudgetMs - (clock() - turnStartMs))
        })
    }

    // Replay safety: a call that started but never produced output must not silently run again.
    val safeMessages = request.messages.map { message ->
        val parts = message.parts.map { part ->
            if (part is UIMessagePart.Tool && part.isInterruptedAttempt) {
                part.copy(
                    approvalState = ToolApprovalState.Denied(
                        "interrupted_unknown_outcome: a previous attempt to execute this tool started " +
                            "but did not complete (process killed mid-execute). Verify the target state before retrying."
                    )
                )
            } else part
        }
        if (parts == message.parts) message else message.copy(parts = parts)
    }
    var history: List<UIMessage> = emptyList()
    var steps = 0

    val hooks = object : AgentHooks {
        override suspend fun prepareStep(messages: List<UIMessage>): StepRequest {
            steps++
            return callbacks.prepareStep(messages.map(::redactExecutedToolInputs))
        }

        // Safety-blocked calls are refused before anyone is asked to approve them.
        override suspend fun denialReason(tool: UIMessagePart.Tool): String? =
            safetyBlock(toolOrigin, tool.toolName, tool.input)?.let { "blocked: ${it.detail}" }

        override suspend fun toolFailure(tool: UIMessagePart.Tool, error: Throwable): List<UIMessagePart> {
            val detail = (error.message ?: error.javaClass.simpleName).take(200)
            return when {
                request.tools.none { it.name == tool.toolName } -> errorEnvelope(
                    "tool_not_found",
                    "Tool '${tool.toolName}' was called but is not among the tools available this turn.",
                )

                runCatching { Json.parseToJsonElement(tool.input.ifBlank { "{}" }) }.isFailure -> errorEnvelope(
                    "invalid_tool_args",
                    "Tool args JSON failed to parse, often a truncated stream. Retry with a shorter call.",
                )

                else -> errorEnvelope("tool_failed", detail)
            }
        }

        override suspend fun isAutoApproved(toolName: String): Boolean = callbacks.isToolAutoApproved(toolName)

        override suspend fun finishStep(message: UIMessage, newPartsFrom: Int): UIMessage =
            callbacks.finishStep(message, newPartsFrom)

        override suspend fun processToolOutput(
            tool: UIMessagePart.Tool,
            output: List<UIMessagePart>,
        ): List<UIMessagePart> = processUpstreamToolOutput(output) { callbacks.truncate(tool.toolCallId, it) }

        override suspend fun pendingParts(): List<UIMessagePart> = callbacks.takeNotices()

        override suspend fun shouldPause(message: UIMessage): Boolean {
            // Turn-level cutoffs: end the run without compacting or restarting.
            if (runState.shouldForceEnd(clock() - turnStartMs, turnBudgetMs)) {
                compactedMessages = null
                return true
            }
            val result = callbacks.onAfterToolExecution(
                (history + message).map(::redactExecutedToolInputs)
            )
            compactedMessages = result
            return result != null
        }
    }

    // Compaction pauses the run; restart on the compacted history for as often as it asks.
    // The step limit covers the whole turn, not each restart.
    var next: AgentRequest? = request.copy(messages = safeMessages, tools = wrappedTools)
    while (next != null) {
        val current = next
        next = null
        // Updates carry the whole list: callers merge them into the conversation by position.
        history = if (current.messages.lastOrNull()?.role == MessageRole.ASSISTANT) {
            current.messages.dropLast(1)
        } else {
            current.messages
        }
        compactedMessages = null
        runAgent(current, hooks).collect { event ->
            when (event) {
                is AgentEvent.MessageUpdated -> {
                    runState.observe(event.message, System.currentTimeMillis())
                    emit(UpstreamEvent.Messages(history + redactExecutedToolInputs(event.message)))
                }

                is AgentEvent.Retrying -> emit(UpstreamEvent.Retrying(event.attempt))

                is AgentEvent.Finished -> {
                    val compacted = compactedMessages
                    val remainingSteps = request.maxSteps - steps
                    if (event.reason is AgentFinishReason.Paused && compacted != null && remainingSteps > 0) {
                        next = current.copy(messages = compacted, maxSteps = remainingSteps)
                    }
                }
            }
        }
    }
}

/** Loop guard, safety gates, time budget and taint around one real tool execution. */
private suspend fun executeGuarded(
    tool: Tool,
    args: JsonElement,
    runState: UpstreamRunState,
    conversationId: Uuid?,
    toolOrigin: ToolCallOrigin,
    remainingMs: Long,
): List<UIMessagePart> {
    val input = args.toString()
    val nowMs = System.currentTimeMillis()
    val loopDecision = runState.checkLoop(tool.name, input, nowMs)
    runState.record(tool.name, input, nowMs)
    if (loopDecision.block) {
        return errorEnvelope(
            "loop_detected",
            "You have already called ${tool.name} with identical arguments " +
                "${loopDecision.priorOccurrences} time(s) in this turn without making progress. " +
                "Stop retrying. Either change the args meaningfully, try a different tool, " +
                "or hand back to the user with what you have so far.",
        )
    }

    safetyBlock(toolOrigin, tool.name, input)?.let { return errorEnvelope(it.code, it.detail) }

    if (remainingMs <= 0L) {
        return errorEnvelope("tool_cancelled_wall_clock", "turn budget exceeded before tool started")
    }
    val result = withTimeoutOrNull(remainingMs) { runToolWithEnvelope { tool.execute(args) } }
        ?: errorEnvelope("tool_cancelled_wall_clock", "tool execution exceeded the turn budget")

    UntrustedTaint.markIfUntrusted(conversationId, tool.name)
    return result
}

private data class SafetyBlock(val code: String, val detail: String)

/** Origin, emergency stop, self-preservation and HARDLINE, in that order. */
private fun safetyBlock(origin: ToolCallOrigin, toolName: String, input: String): SafetyBlock? {
    OriginPolicy.denial(origin, toolName)?.let { return SafetyBlock("origin_denied", it) }
    if (EmergencyStopGate.isStopped()) {
        return SafetyBlock("emergency_stop", "emergency stop is set; tool was not executed")
    }
    SelfPreservationPolicy.check(toolName, input)?.let {
        return SafetyBlock("self_preservation", "blocked by safety floor: $it")
    }
    HardlineCommandGuard.checkTool(toolName, input)?.let {
        return SafetyBlock(
            "hardline",
            "blocked by safety floor (hardline): $it. This command cannot run via the agent under any circumstances.",
        )
    }
    return null
}

private fun errorEnvelope(code: String, detail: String): List<UIMessagePart> = listOf(
    UIMessagePart.Text(
        buildJsonObject {
            put("error", code)
            put("detail", detail)
        }.toString()
    )
)
