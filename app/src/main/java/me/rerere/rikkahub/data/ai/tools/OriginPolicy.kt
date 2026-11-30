package me.rerere.rikkahub.data.ai.tools

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * Restriction-only. An origin can remove tools; it can never add one the user did not enable.
 * Denials are checked before YOLO and before execution.
 */
enum class ToolCallOrigin {
    LocalChat,
    TrustedWorkflow,
    SubAgent,
    Telegram,
    WebServer,
    ExternalIntent,
    Mcp,
    SystemAssistant,
}

object OriginPolicy {
    private val SENSITIVE_PREFIXES = listOf(
        "shizuku_",
        "termux_",
        "ssh_host",
        "send_sms",
        "place_call",
        "keystore_",
        "apk_install",
        "install_apk",
    )

    fun denial(origin: ToolCallOrigin, toolName: String): String? {
        if (origin == ToolCallOrigin.LocalChat || origin == ToolCallOrigin.TrustedWorkflow) return null
        val name = toolName.lowercase()
        val hit = SENSITIVE_PREFIXES.firstOrNull { name.startsWith(it) } ?: return null
        return "origin ${origin.name} may not call $toolName ($hit)"
    }

    fun yoloApplies(origin: ToolCallOrigin): Boolean =
        origin == ToolCallOrigin.LocalChat || origin == ToolCallOrigin.TrustedWorkflow
}

object ToolCallOriginResolver {
    private val pinned = ConcurrentHashMap<Uuid, ToolCallOrigin>()

    fun pin(conversationId: Uuid, origin: ToolCallOrigin) {
        pinned[conversationId] = origin
    }

    fun clear(conversationId: Uuid) {
        pinned.remove(conversationId)
    }

    fun of(conversationId: Uuid): ToolCallOrigin {
        pinned[conversationId]?.let { return it }
        return when {
            HeadlessConversations.shouldAutoApprove(conversationId) -> ToolCallOrigin.TrustedWorkflow
            HeadlessConversations.isHeadless(conversationId) -> ToolCallOrigin.Telegram
            else -> ToolCallOrigin.LocalChat
        }
    }
}
