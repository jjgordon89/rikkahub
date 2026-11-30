package me.rerere.rikkahub.data.ai.tools

import java.io.File

/**
 * Cap inline tool text, keep the tail, and spill the full output beside a pointer.
 * Truncates on a line boundary so a mid-UTF-8 cut is not the common case.
 */
object ToolOutputLimiter {
    const val DEFAULT_CAP_CHARS = 16 * 1024

    data class Limited(
        val inline: String,
        val spilledPath: String?,
        val truncated: Boolean,
    )

    fun limit(
        toolCallId: String,
        text: String,
        outputDir: File,
        capChars: Int = DEFAULT_CAP_CHARS,
    ): Limited {
        if (text.length <= capChars) return Limited(text, null, false)
        outputDir.mkdirs()
        val file = File(outputDir, "${toolCallId}.txt")
        file.writeText(text)
        val tail = tailOnLine(text, capChars / 4)
        val pointer = "Full output saved to: ${file.absolutePath} (${text.length} chars). Showing the tail.\n"
        return Limited(pointer + tail, file.absolutePath, true)
    }

    internal fun tailOnLine(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val start = text.length - maxChars
        val line = text.indexOf('\n', start).let { if (it == -1 || it >= text.lastIndex) start else it + 1 }
        return text.substring(line.coerceAtMost(text.lastIndex))
    }
}
