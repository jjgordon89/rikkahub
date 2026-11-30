package me.rerere.rikkahub.data.ai

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentFinishReason
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.HardlineCommandGuard
import me.rerere.rikkahub.data.ai.tools.OriginPolicy
import me.rerere.rikkahub.data.ai.tools.ToolCallOrigin
import me.rerere.rikkahub.data.ai.tools.ToolOutputLimiter
import me.rerere.rikkahub.data.ai.tools.UntrustedTaint
import me.rerere.rikkahub.data.ai.tools.buildMemoryTools
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.MessageTransformer
import me.rerere.rikkahub.data.ai.transformers.OutputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.transforms
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemory
import me.rerere.rikkahub.data.preferences.ExperimentalFlags
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.ai.AILoggingManager
import me.rerere.rikkahub.data.safety.EmergencyStopGate

import me.rerere.rikkahub.data.safety.SelfPreservationPolicy
import me.rerere.rikkahub.data.ai.transformers.onGenerationFinish
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import me.rerere.rikkahub.data.ai.limits.ToolRuntimeLimits
import kotlin.uuid.Uuid

private const val TAG = "UpstreamAgentRunner"

/**
 * R17 dual-path adapter: when [ExperimentalFlags.Flag.UpstreamAgentLoop] is on, [GenerationLoop.generateText]
 * delegates here instead of the legacy loop body.
 *
 * The generic [runAgent] loop in :ai handles model stepping, retries, approval pauses, notices, and
 * cancellation-safe state updates. Every fork differentiator is injected through [AgentHooks] and by
 * pre-wrapping each tool's [Tool.execute] with fork-specific checks (loop guard, safety gates,
 * wall-clock timeout, taint marking, structured error envelopes).
 *
 * Nothing here grants capability: [toolFilter] can only remove tools, and every safety gate runs on
 * both the fresh-Auto and persisted-Approved paths.
 */
class UpstreamAgentRunner(
    private val context: Context,
    private val providerManager: ProviderManager,
    private val json: Json,
    private val memoryRepo: MemoryRepository,
    private val conversationRepo: ConversationRepository,
    private val aiLoggingManager: AILoggingManager,
    private val systemPromptBuilder: SystemPromptBuilder,
) {

    /**
     * Entry point used by [GenerationLoop.generateText] when the upstream loop flag is enabled.
     */
    fun generateText(
        settings: Settings,
        model: Model,
        messages: List<UIMessage>,
        inputTransformers: List<InputMessageTransformer>,
        outputTransformers: List<OutputMessageTransformer>,
        assistant: Assistant,
        memories: List<AssistantMemory>?,
        tools: List<Tool>,
        maxSteps: Int,
        processingStatus: kotlinx.coroutines.flow.MutableStateFlow<String?>,
        onAfterToolExecution: suspend (List<UIMessage>) -> List<UIMessage>?,
        onBeforeModelRequest: suspend () -> Unit,
        isToolAutoApproved: suspend (String) -> Boolean,
        systemAddendum: String?,
        conversationSystemPrompt: String?,
        conversationId: Uuid?,
        conversationModeInjectionIds: Set<Uuid> = emptySet(),
        conversationLorebookIds: Set<Uuid> = emptySet(),
        workspaceCwd: String? = null,
        toolOrigin: ToolCallOrigin = ToolCallOrigin.LocalChat,
        toolFilter: (List<Tool>) -> List<Tool> = { it },
        takeNotices: () -> List<UIMessagePart.Notice> = { emptyList() },
    ): Flow<GenerationChunk> = flow {
        val provider = model.findProvider(settings.providers) ?: error("Provider not found")
        val providerImpl = providerManager.getProviderByType(provider)

        // --- Build the tool list, including memory tools if enabled -------------------------
        val allTools = buildList {
            if (assistant.enableMemory) {
                val memoryAssistantId = if (assistant.useGlobalMemory) {
                    MemoryRepository.GLOBAL_MEMORY_ID
                } else {
                    assistant.id.toString()
                }
                buildMemoryTools(
                    json = json,
                    onCreation = { content ->
                        memoryRepo.addMemory(memoryAssistantId, content)
                    },
                    onUpdate = { id, content ->
                        memoryRepo.updateContent(id, content)
                    },
                    onDelete = { id ->
                        memoryRepo.deleteMemory(id)
                    },
                ).let(this::addAll)
            }
            val filtered = toolFilter(tools)
            // Restriction-only guard: a filter can never smuggle in a tool it wasn't given.
            addAll(filtered.filter { candidate -> tools.any { it.name == candidate.name } })
        }

        val turnStartMs = SystemClock.elapsedRealtime()
        var loopGuardTripCount = 0
        var compactedMessages: List<UIMessage>? = null
        val hasShellAccess = allTools.any { it.name == "workspace_shell" }

        // Track the full message history so compaction can see it.
        val initialHistory = if (messages.lastOrNull()?.role == MessageRole.ASSISTANT) {
            messages.dropLast(1)
        } else {
            messages
        }

        requestMessages = messages

        // --- Wrap each tool's execute with all fork pre-execution checks --------------------
        // We wrap me.rerere.ai.core.Tool.execute so that the fork's loop guard, safety gates,
        // wall-clock timeout, and taint marking run before/around the real execute body.
        // Error envelopes returned here are written back to the correct toolCallId by runAgent's
        // executeTools, so we don't need toolCallId inside the wrapper.
        val wrappedTools = allTools.map { tool ->
            tool.copy(execute = { args ->
                forkExecuteTool(
                    toolName = tool.name,
                    input = json.encodeToString(args),
                    args = args,
                    allTools = allTools,
                    hasShellAccess = hasShellAccess,
                    turnStartMs = turnStartMs,
                    conversationId = conversationId,
                    toolOrigin = toolOrigin,
                )
            })
        }

        // --- Replay safety: flip interrupted tools to Denied --------------------------------
        val safeMessages = messages.map { msg ->
            val newParts = msg.parts.map { part ->
                if (part is UIMessagePart.Tool && part.isInterruptedAttempt) {
                    Log.w(TAG, "replay: ${part.toolName} (${part.toolCallId}) had executionStartedAt set with empty output → Denied")
                    part.copy(approvalState = ToolApprovalState.Denied(
                        "interrupted_unknown_outcome: a previous attempt to execute this tool started " +
                            "but did not complete (process killed mid-execute). Verify the target state before retrying."
                    ))
                } else part
            }
            if (newParts == msg.parts) msg else msg.copy(parts = newParts)
        }

        val request = AgentRequest(
            provider = providerImpl,
            providerSetting = provider,
            messages = safeMessages,
            tools = wrappedTools,
            stream = assistant.streamOutput,
            maxSteps = maxSteps,
            retry = if (settings.networkSetting.enableAutoRetry) {
                me.rerere.ai.agent.RetryPolicy.NETWORK
            } else {
                me.rerere.ai.agent.RetryPolicy.NONE
            },
        )

        var currentAssistantMessage: UIMessage? = null

        val hooks = object : AgentHooks {
            override suspend fun prepareStep(messages: List<UIMessage>): StepRequest {
                onBeforeModelRequest()
                return buildProviderRequest(
                    context = context,
                    systemPromptBuilder = systemPromptBuilder,
                    conversationRepo = conversationRepo,
                    assistant = assistant,
                    settings = settings,
                    systemAddendum = systemAddendum,
                    messages = messages,
                    model = model,
                    tools = wrappedTools,
                    memories = memories ?: emptyList(),
                    transformers = inputTransformers,
                    processingStatus = processingStatus,
                    conversationSystemPrompt = conversationSystemPrompt,
                    conversationId = conversationId,
                    conversationModeInjectionIds = conversationModeInjectionIds,
                    conversationLorebookIds = conversationLorebookIds,
                    workspaceCwd = workspaceCwd,
                )
            }

            override suspend fun finishStep(message: UIMessage, newPartsFrom: Int): UIMessage =
                transformNewParts(message, newPartsFrom) {
                    it.transforms(
                        transformers = outputTransformers,
                        context = context,
                        model = model,
                        assistant = assistant,
                        settings = settings,
                    )
                        .visualTransforms(
                            transformers = outputTransformers,
                            context = context,
                            model = model,
                            assistant = assistant,
                            settings = settings,
                        )
                        .onGenerationFinish(
                            transformers = outputTransformers,
                            context = context,
                            model = model,
                            assistant = assistant,
                            settings = settings,
                        )
                }

            override suspend fun processToolOutput(
                tool: UIMessagePart.Tool,
                output: List<UIMessagePart>,
            ): List<UIMessagePart> {
                // Skip error envelopes (they already have structured error format)
                val hasError = output.any { p ->
                    p is UIMessagePart.Text && p.text.contains("""error""", ignoreCase = true)
                }
                if (hasError) return output

                // Empty output → placeholder so the loop doesn't re-run the tool
                val normalized = normalizeEmptyToolOutput(output)

                // Output truncation (oversized text spilled to /tool_outputs/)
                return maybeTruncateToolOutput(
                    toolCallId = tool.toolCallId,
                    output = normalized,
                    hasShellAccess = hasShellAccess,
                )
            }

            override suspend fun pendingParts(): List<UIMessagePart> = takeNotices()

            override suspend fun shouldPause(message: UIMessage): Boolean {
                val fullMessages = initialHistory + listOf(message)
                val result = onAfterToolExecution(fullMessages)
                compactedMessages = result
                return result != null
            }
        }

        runAgent(request, hooks).collect { event ->
            when (event) {
                is AgentEvent.MessageUpdated -> {
                    processingStatus.value = null
                    currentAssistantMessage = event.message
                    emit(GenerationChunk.Messages(listOf(event.message)))
                }
                is AgentEvent.Retrying -> {
                    processingStatus.value = retryStatusText(
                        context = context,
                        retryNumber = event.attempt.retry.toLong(),
                        maxRetries = event.attempt.maxRetries.toLong(),
                        failure = event.attempt.cause,
                    )
                }
                is AgentEvent.Finished -> {
                    when (event.reason) {
                        is AgentFinishReason.Paused -> {
                            // Compaction requested: restart with compacted history
                            if (compactedMessages != null) {
                                val restartRequest = request.copy(messages = compactedMessages!!)
                                runAgent(restartRequest, hooks).collect { restartEvent ->
                                    when (restartEvent) {
                                        is AgentEvent.MessageUpdated -> {
                                            processingStatus.value = null
                                            currentAssistantMessage = restartEvent.message
                                            emit(GenerationChunk.Messages(listOf(restartEvent.message)))
                                        }
                                        is AgentEvent.Retrying -> {
                                            processingStatus.value = retryStatusText(
                                                context = context,
                                                retryNumber = restartEvent.attempt.retry.toLong(),
                                                maxRetries = restartEvent.attempt.maxRetries.toLong(),
                                                failure = restartEvent.attempt.cause,
                                            )
                                        }
                                        is AgentEvent.Finished -> {
                                            // Terminal
                                        }
                                    }
                                }
                            }
                        }
                        is AgentFinishReason.Completed,
                        is AgentFinishReason.AwaitingApproval,
                        is AgentFinishReason.StepLimitReached -> {
                            // Normal terminal reasons
                        }
                    }
                }
            }
        }

        processingStatus.value = null
    }.flowOn(Dispatchers.IO)

    // ------------------------------------------------------------------
    // Fork-specific tool execution (wrapped around upstream's definition.execute)
    // ------------------------------------------------------------------

    private suspend fun forkExecuteTool(
        toolName: String,
        input: String,
        args: kotlinx.serialization.json.JsonElement,
        allTools: List<Tool>,
        hasShellAccess: Boolean,
        turnStartMs: Long,
        conversationId: Uuid?,
        toolOrigin: ToolCallOrigin,
    ): List<UIMessagePart> {
        val toolDef = allTools.find { it.name == toolName }
            ?: return errorOutput("tool_not_found", "Tool '$toolName' was called but is not among the tools available this turn.")

        // Loop guard: check whether the model has already called this exact tool with the same
        // args multiple times in this turn.
        val signature = toolName + "::" + input
        val turnStartIndex = requestMessages.indexOfLast { it.role == MessageRole.USER }
        val turnSlice = requestMessages.subList((turnStartIndex + 1).coerceAtLeast(0), requestMessages.size)
        val priorCalls = turnSlice.flatMap { msg ->
            val epochMs = (msg.finishedAt ?: msg.createdAt)
                .toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            msg.parts.filterIsInstance<UIMessagePart.Tool>()
                .filter { it.isExecuted }
                .map { PriorToolCall(it.toolName, it.toolName + "::" + it.input, epochMs) }
        }
        val loopDecision = LoopGuard.evaluate(
            priorCalls = priorCalls,
            toolName = toolName,
            signature = signature,
            nowMs = System.currentTimeMillis(),
        )
        if (loopDecision.block) {
            return errorOutput(
                "loop_detected",
                "You have already called $toolName with identical arguments " +
                    "${loopDecision.priorOccurrences} time(s) in this turn without making progress. " +
                    "Stop retrying. Either change the args meaningfully, try a different tool, " +
                    "or hand back to the user with what you have so far.",
            )
        }

        // Safety gates (run on both fresh Auto and persisted Approved calls)
        val originDenial = OriginPolicy.denial(toolOrigin, toolName)
        if (originDenial != null) {
            return errorOutput("origin_denied", originDenial)
        }
        if (EmergencyStopGate.isStopped()) {
            return errorOutput("emergency_stop", "emergency stop is set; tool was not executed")
        }
        val selfPreservationReason = SelfPreservationPolicy.check(toolName, input)
        if (selfPreservationReason != null) {
            return errorOutput("self_preservation", "blocked by safety floor: $selfPreservationReason")
        }
        val hardlineReason = HardlineCommandGuard.checkTool(toolName, input)
        if (hardlineReason != null) {
            return errorOutput(
                "hardline",
                "blocked by safety floor (hardline): $hardlineReason. " +
                    "This command cannot run via the agent under any circumstances.",
            )
        }

        // Mark execution started (mirrors the legacy mark-then-execute breadcrumb)
        val markedStart = Clock.System.now().toEpochMilliseconds()

        // Wall-clock budget check
        val remainingMs = ToolRuntimeLimits.turnBudgetMs - (SystemClock.elapsedRealtime() - turnStartMs)
        val result = if (remainingMs <= 0L) {
            errorOutput("tool_cancelled_wall_clock", "turn budget exceeded before tool started")
        } else {
            withTimeoutOrNull(remainingMs) {
                toolDef.execute(args)
            } ?: run {
                errorOutput("tool_cancelled_wall_clock", "tool execution exceeded the turn budget")
            }
        }

        // Mark untrusted taint
        UntrustedTaint.markIfUntrusted(conversationId, toolName)

        return result
    }

    // ------------------------------------------------------------------
    // Helpers (mirroring GenerationLoop internals)
    // ------------------------------------------------------------------

    private var requestMessages: List<UIMessage> = emptyList()

    private fun errorOutput(code: String, detail: String): List<UIMessagePart> {
        return listOf(
            UIMessagePart.Text(
                json.encodeToString(
                    buildJsonObject {
                        put("error", code)
                        put("detail", detail)
                    }
                )
            )
        )
    }

    private suspend fun transformNewParts(
        message: UIMessage,
        newPartsFrom: Int,
        transform: suspend (List<UIMessage>) -> List<UIMessage>,
    ): UIMessage {
        val transformed = transform(listOf(message.copy(parts = message.parts.drop(newPartsFrom)))).single()
        return transformed.copy(parts = message.parts.take(newPartsFrom) + transformed.parts)
    }

    private fun retryStatusText(
        context: Context,
        retryNumber: Long,
        maxRetries: Long,
        failure: Throwable,
    ): String {
        return context.getString(
            R.string.chat_page_retrying,
            retryNumber,
            maxRetries,
            retryFailureReason(failure),
        )
    }

    private fun retryFailureReason(failure: Throwable): String =
        generateSequence(failure) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf { it.isNotEmpty() } }
            .firstOrNull()
            ?.replace(Regex("\\s+"), " ")
            ?.take(240)
            ?: failure.javaClass.simpleName

    private fun maybeTruncateToolOutput(
        toolCallId: String,
        output: List<UIMessagePart>,
        hasShellAccess: Boolean,
    ): List<UIMessagePart> {
        val textParts = output.filterIsInstance<UIMessagePart.Text>()
        val nonTextParts = output.filter { it !is UIMessagePart.Text }
        val totalChars = textParts.sumOf { it.text.length }

        if (totalChars <= ToolOutputLimiter.DEFAULT_CAP_CHARS) return output

        Log.i(TAG, "maybeTruncateToolOutput: truncating tool $toolCallId output ($totalChars chars)")
        val fullText = textParts.joinToString("\n") { it.text }
        val outputDir = File(context.filesDir, "tool_outputs")
        val limited = ToolOutputLimiter.limit(
            toolCallId = toolCallId,
            text = fullText,
            outputDir = outputDir,
        )
        return listOf(UIMessagePart.Text(limited.inline)) + nonTextParts
    }
}
