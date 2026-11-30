package me.rerere.ai.ui

/**
 * Split each [UIMessagePart.Notice] out of its message into a synthetic user message at the
 * same position. Call last when assembling a provider request (plan R14).
 *
 * Notices in an assistant message were picked up mid-turn, so they only appear after a batch
 * of executed tools. `[Tool, Notice]` becomes assistant(tool calls) → tool results →
 * user(notice), which is the order the model actually experienced.
 *
 * A message with no notices is returned as the same instance, so requests without notices
 * are unchanged byte for byte.
 *
 * Adapted from upstream RikkaHub `expandNotices` (AGPL-3.0).
 */
fun List<UIMessage>.expandNotices(): List<UIMessage> = flatMap { message ->
    if (message.parts.none { it is UIMessagePart.Notice }) {
        return@flatMap listOf(message)
    }
    buildList {
        val buffer = mutableListOf<UIMessagePart>()
        fun flush() {
            if (buffer.isNotEmpty()) add(message.copy(parts = buffer.toList()))
            buffer.clear()
        }
        message.parts.forEach { part ->
            if (part is UIMessagePart.Notice) {
                flush()
                add(
                    UIMessage.user(part.text).copy(
                        // Fixed identity: a per-request random id/time would change the request
                        // prefix on every step and defeat provider prompt caching.
                        createdAt = message.createdAt,
                        isSynthetic = true,
                    )
                )
            } else {
                buffer.add(part)
            }
        }
        flush()
    }
}
