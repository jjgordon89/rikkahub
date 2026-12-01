package me.rerere.rikkahub.data.ai

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.ToolCallOrigin
import me.rerere.rikkahub.data.ai.tools.ToolOutputLimiter
import me.rerere.rikkahub.data.ai.tools.buildMemoryTools
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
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

import me.rerere.rikkahub.data.ai.transformers.onGenerationFinish
import java.io.File
import me.rerere.rikkahub.data.ai.limits.ToolRuntimeLimits
import kotlin.uuid.Uuid

private const val TAG = "UpstreamAgentRunner"

/**
 * R17 dual-path adapter: when [ExperimentalFlags.Flag.UpstreamAgentLoop] is on, [GenerationLoop.generateText]
 * delegates here instead of the legacy loop body.
 *
 * The generic [runAgent] loop in :ai handles model stepping, retries, approval pauses, notices, and
 * cancellation-safe state updates. Every fork differentiator is applied by [driveUpstreamAgent],
 * which wraps each tool's [Tool.execute] with fork-specific checks (loop guard, safety gates,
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

        val hasShellAccess = allTools.any { it.name == "workspace_shell" }

        val request = AgentRequest(
            provider = providerImpl,
            providerSetting = provider,
            messages = messages,
            tools = allTools,
            stream = assistant.streamOutput,
            maxSteps = maxSteps,
            retry = if (settings.networkSetting.enableAutoRetry) {
                me.rerere.ai.agent.RetryPolicy.NETWORK
            } else {
                me.rerere.ai.agent.RetryPolicy.NONE
            },
        )

        val callbacks = UpstreamCallbacks(
            prepareStep = { stepMessages ->
                onBeforeModelRequest()
                buildProviderRequest(
                    context = context,
                    systemPromptBuilder = systemPromptBuilder,
                    conversationRepo = conversationRepo,
                    assistant = assistant,
                    settings = settings,
                    systemAddendum = systemAddendum,
                    messages = stepMessages,
                    model = model,
                    tools = allTools,
                    memories = memories ?: emptyList(),
                    transformers = inputTransformers,
                    processingStatus = processingStatus,
                    conversationSystemPrompt = conversationSystemPrompt,
                    conversationId = conversationId,
                    conversationModeInjectionIds = conversationModeInjectionIds,
                    conversationLorebookIds = conversationLorebookIds,
                    workspaceCwd = workspaceCwd,
                )
            },
            finishStep = { message, newPartsFrom ->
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
            },
            truncate = { toolCallId, output ->
                maybeTruncateToolOutput(toolCallId, output, hasShellAccess)
            },
            takeNotices = takeNotices,
            isToolAutoApproved = isToolAutoApproved,
            onAfterToolExecution = onAfterToolExecution,
        )

        driveUpstreamAgent(
            request = request,
            callbacks = callbacks,
            conversationId = conversationId,
            toolOrigin = toolOrigin,
            turnBudgetMs = ToolRuntimeLimits.turnBudgetMs,
            clock = SystemClock::elapsedRealtime,
        ).collect { event ->
            when (event) {
                is UpstreamEvent.Messages -> {
                    processingStatus.value = null
                    emit(GenerationChunk.Messages(event.messages))
                }

                is UpstreamEvent.Retrying -> processingStatus.value = retryStatusText(
                    context = context,
                    retryNumber = event.attempt.retry.toLong(),
                    maxRetries = event.attempt.maxRetries.toLong(),
                    failure = event.attempt.cause,
                )
            }
        }

        processingStatus.value = null
    }.flowOn(Dispatchers.IO)

    // ------------------------------------------------------------------
    // Helpers (mirroring GenerationLoop internals)
    // ------------------------------------------------------------------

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
