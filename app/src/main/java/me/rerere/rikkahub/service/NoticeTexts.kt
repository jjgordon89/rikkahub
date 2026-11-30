package me.rerere.rikkahub.service

import me.rerere.rikkahub.data.ai.tools.ToolOutputLimiter
import me.rerere.workspace.BackgroundStatus

/** R14: what the model reads when a runtime event arrives. Bounded so a notice stays cheap. */
internal object NoticeTexts {
    const val TAIL_CHARS = 2_000

    fun backgroundExit(status: BackgroundStatus): String = buildString {
        append("Background command ${status.id} exited")
        status.exitCode?.let { append(" with code $it") }
        append(": ${status.command.take(200)}")
        appendTail("stdout", status.stdout, status.droppedStdout)
        appendTail("stderr", status.stderr, status.droppedStderr)
        append("\nUse workspace_background_status with this id for the full retained output.")
    }

    private fun StringBuilder.appendTail(label: String, text: String, dropped: Long) {
        if (text.isBlank()) return
        val tail = ToolOutputLimiter.tailOnLine(text.trimEnd(), TAIL_CHARS)
        val omitted = dropped + (text.trimEnd().length - tail.length)
        append("\n--- $label")
        if (omitted > 0) append(" (last ${tail.length} chars; $omitted earlier chars omitted)")
        append(" ---\n")
        append(tail)
    }
}
