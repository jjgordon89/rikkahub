package me.rerere.rikkahub.data.ai.diagnostics

import java.util.ArrayDeque
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/**
 * Character counts per request segment. Counts only — never message text.
 * Token estimates use the common 4-chars-per-token heuristic.
 */
data class RequestBreakdown(
    val systemChars: Int,
    val memoryChars: Int,
    val toolSchemaChars: Int,
    val historyChars: Int,
    val toolOutputChars: Int,
    val attachmentChars: Int,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val cachedTokens: Int? = null,
) {
    val estimatedInputTokens: Int
        get() = estimateTokens(systemChars + memoryChars + toolSchemaChars + historyChars + toolOutputChars + attachmentChars)

    val cacheHitRatio: Double?
        get() {
            val prompt = promptTokens ?: return null
            val cached = cachedTokens ?: return null
            if (prompt <= 0) return null
            return cached.toDouble() / prompt.toDouble()
        }
}

fun estimateTokens(chars: Int): Int = if (chars <= 0) 0 else (chars + 3) / 4

fun buildRequestBreakdown(
    messages: List<UIMessage>,
    tools: List<Tool> = emptyList(),
    memoryChars: Int = 0,
    promptTokens: Int? = null,
    completionTokens: Int? = null,
    cachedTokens: Int? = null,
): RequestBreakdown {
    var systemChars = 0
    var historyChars = 0
    var toolOutputChars = 0
    var attachmentChars = 0
    for (message in messages) {
        for (part in message.parts) {
            when (part) {
                is UIMessagePart.Tool -> {
                    toolOutputChars += part.output.sumOf { outputChars(it) }
                    historyChars += part.toolName.length + part.input.length
                }
                is UIMessagePart.Image,
                is UIMessagePart.Video,
                is UIMessagePart.Audio,
                is UIMessagePart.Document -> attachmentChars += outputChars(part)
                else -> {
                    val chars = outputChars(part)
                    if (message.role == MessageRole.SYSTEM) systemChars += chars else historyChars += chars
                }
            }
        }
    }
    val toolSchemaChars = tools.sumOf { tool ->
        tool.name.length + tool.description.length + (tool.parameters()?.toString()?.length ?: 0)
    }
    return RequestBreakdown(
        systemChars = systemChars,
        memoryChars = memoryChars,
        toolSchemaChars = toolSchemaChars,
        historyChars = historyChars,
        toolOutputChars = toolOutputChars,
        attachmentChars = attachmentChars,
        promptTokens = promptTokens,
        completionTokens = completionTokens,
        cachedTokens = cachedTokens,
    )
}

private fun outputChars(part: UIMessagePart): Int = when (part) {
    is UIMessagePart.Text -> part.text.length
    is UIMessagePart.Reasoning -> part.reasoning.length
    is UIMessagePart.Image -> part.url.length
    is UIMessagePart.Video -> part.url.length
    is UIMessagePart.Audio -> part.url.length
    is UIMessagePart.Document -> part.fileName.length + part.url.length
    is UIMessagePart.Tool -> part.input.length + part.output.sumOf { outputChars(it) }
    is UIMessagePart.Notice -> part.text.length
    else -> 0
}

/** In-memory rolling window. No network, no persistence, no message content. */
object RequestBreakdownLog {
    private const val CAPACITY = 32
    private val recent = ArrayDeque<RequestBreakdown>()

    @Synchronized
    fun record(breakdown: RequestBreakdown) {
        if (recent.size >= CAPACITY) recent.removeFirst()
        recent.addLast(breakdown)
    }

    @Synchronized
    fun snapshot(): List<RequestBreakdown> = recent.toList()

    @Synchronized
    fun recordProviderUsage(promptTokens: Int, completionTokens: Int, cachedTokens: Int) {
        val previous = recent.lastOrNull()
        val updated = (previous ?: RequestBreakdown(0, 0, 0, 0, 0, 0)).copy(
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            cachedTokens = cachedTokens,
        )
        if (previous == null) {
            record(updated)
        } else {
            recent.removeLast()
            recent.addLast(updated)
        }
    }

    @Synchronized
    fun clear() {
        recent.clear()
    }
}

/** Fixed shapes used as the Phase 0 cost baseline before a device run can report provider tokens. */
fun phaseZeroBenchmarkEstimates(): List<Pair<String, RequestBreakdown>> {
    fun text(role: MessageRole, body: String) = UIMessage(role = role, parts = listOf(UIMessagePart.Text(body)))
    val system = "You are a careful on-device assistant. ".repeat(8)
    val short = buildRequestBreakdown(
        messages = listOf(
            text(MessageRole.SYSTEM, system),
            text(MessageRole.USER, "What is 2 + 2?"),
            text(MessageRole.ASSISTANT, "4"),
            text(MessageRole.USER, "And 3 + 3?"),
        ),
    )
    val toolRun = buildRequestBreakdown(
        messages = listOf(text(MessageRole.SYSTEM, system)) + (1..20).map { step ->
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(
                    UIMessagePart.Tool(
                        toolCallId = "t$step",
                        toolName = "workspace_shell",
                        input = "{\"cmd\":\"ls\"}",
                        output = listOf(UIMessagePart.Text("file-$step\n".repeat(40))),
                    )
                ),
            )
        },
        tools = List(12) { index ->
            Tool(
                name = "tool_$index",
                description = "schema ".repeat(20),
                execute = { emptyList() },
            )
        },
    )
    val workflow = buildRequestBreakdown(
        messages = listOf(
            text(MessageRole.SYSTEM, system),
            text(MessageRole.USER, "Run the morning checklist and report what failed."),
            text(MessageRole.ASSISTANT, "Checked disk, backups, and the inbox. One backup is stale."),
        ),
        memoryChars = 1_200,
    )
    val subAgent = buildRequestBreakdown(
        messages = listOf(
            text(MessageRole.SYSTEM, system + "You are a child agent. Return only the finding."),
            text(MessageRole.USER, "Inspect the last 20 tool results and name the largest file."),
            text(MessageRole.ASSISTANT, "file-20 is the largest in this sample."),
        ),
    )
    return listOf(
        "short-chat" to short,
        "20-step-tool-run" to toolRun,
        "workflow-run" to workflow,
        "sub-agent-run" to subAgent,
    )
}
