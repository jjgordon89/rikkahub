package me.rerere.rikkahub.data.ai.tools

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * Once a turn has read untrusted content, egress tools must ask even if YOLO or an
 * allow-list would otherwise auto-approve. Restriction only.
 */
object UntrustedTaint {
    private val tainted = ConcurrentHashMap.newKeySet<Uuid>()

    private val UNTRUSTED_PREFIXES = listOf(
        "read_sms",
        "list_notification",
        "search_web",
        "fetch_",
        "browser_",
        "clipboard",
        "read_email",
    )

    private val EGRESS_PREFIXES = listOf(
        "send_sms",
        "place_call",
        "ssh_exec",
        "telegram_send",
        "http_post",
        "apk_install",
        "install_apk",
        "keystore_",
    )

    fun markIfUntrusted(conversationId: Uuid?, toolName: String) {
        if (conversationId == null) return
        val name = toolName.lowercase()
        if (UNTRUSTED_PREFIXES.any { name.startsWith(it) }) tainted.add(conversationId)
    }

    fun isTainted(conversationId: Uuid?): Boolean = conversationId != null && conversationId in tainted

    fun requiresApproval(conversationId: Uuid?, toolName: String): Boolean {
        if (!isTainted(conversationId)) return false
        val name = toolName.lowercase()
        return EGRESS_PREFIXES.any { name.startsWith(it) }
    }

    fun clear(conversationId: Uuid) {
        tainted.remove(conversationId)
    }
}
