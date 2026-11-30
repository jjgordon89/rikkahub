package me.rerere.rikkahub.data.ai

import me.rerere.ai.ui.UIMessagePart

/**
 * Bounded recovery of tool calls that some OpenAI-compatible models emit inside text.
 * Off unless the caller opts in. Recovered calls are not auto-approved.
 */
object DsmlRecoveryFlag {
    var enabled: Boolean
        get() = me.rerere.rikkahub.data.preferences.ExperimentalFlags.isEnabled(
            me.rerere.rikkahub.data.preferences.ExperimentalFlags.Flag.DsmlRecovery,
        )
        set(value) = me.rerere.rikkahub.data.preferences.ExperimentalFlags.set(
            me.rerere.rikkahub.data.preferences.ExperimentalFlags.Flag.DsmlRecovery,
            value,
        )
}

object DsmlToolCallRecovery {
    const val MAX_SCAN_CHARS = 64 * 1024
    const val MAX_CALLS = 20

    private val CALL = Regex(
        """<tool_call>\s*([A-Za-z0-9_]{1,64})\s*(\{.*?\})</tool_call>""",
        setOf(RegexOption.DOT_MATCHES_ALL),
    )

    fun recover(text: String, allowedToolNames: Set<String>): List<UIMessagePart.Tool> {
        if (text.length > MAX_SCAN_CHARS) return emptyList()
        if (!text.contains("<tool_call>")) return emptyList()
        val calls = ArrayList<UIMessagePart.Tool>()
        for (match in CALL.findAll(text)) {
            if (calls.size >= MAX_CALLS) break
            val name = match.groupValues[1]
            if (name !in allowedToolNames) continue
            val args = match.groupValues[2]
            if (args.length > 8 * 1024) continue
            calls += UIMessagePart.Tool(
                toolCallId = "recovered-${calls.size}-$name",
                toolName = name,
                input = args,
                approvalState = me.rerere.ai.ui.ToolApprovalState.Pending,
            )
        }
        return calls
    }

    /** Remove malformed or untrusted tool-call blocks so they are not shown as protocol text. */
    fun stripBlocks(text: String): String =
        text.replace(Regex("""<tool_call>.*?</tool_call>""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""<tool_call>.*""", RegexOption.DOT_MATCHES_ALL), "")
}
