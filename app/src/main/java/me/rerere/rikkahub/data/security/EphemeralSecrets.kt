package me.rerere.rikkahub.data.security

import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/**
 * Plan R15 — a secret a tool reveals reaches the model in exactly one provider request and
 * is never stored.
 *
 * The tool saves `[SECRET_REVEALED:<token>]` in its result. When the next request for the
 * same conversation is assembled, [materialize] swaps the real value into the PROVIDER COPY
 * and consumes the token. The transcript, Room, backups, compaction summaries and Telegram
 * only ever hold the placeholder. A later request sees `[SECRET_EPHEMERAL_EXPIRED]`.
 *
 * Honest limits: the value briefly exists as a JVM String in the outgoing request and in
 * the provider's own logs; only the stored copy here is zeroed. Workflow direct-mode runs
 * never assemble a request, so they only ever get the placeholder.
 */
object EphemeralSecrets {
    const val TTL_MS = 2 * 60_000L
    const val EXPIRED = "[SECRET_EPHEMERAL_EXPIRED]"
    private const val PREFIX = "[SECRET_REVEALED:"

    private class Entry(val conversationId: String?, val value: CharArray, val expiresAt: Long)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val random = SecureRandom()
    private val MARKER = Regex("""\[SECRET_REVEALED:([a-f0-9]{32})]""")

    @Volatile
    internal var clock: () -> Long = System::currentTimeMillis

    /** Store [value] for one use and return the placeholder the tool should report. */
    fun issue(conversationId: String?, value: CharArray): String {
        sweep()
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        entries[token] = Entry(conversationId, value.copyOf(), clock() + TTL_MS)
        value.fill('\u0000')
        return "$PREFIX$token]"
    }

    /**
     * Swap live tokens in tool outputs for their values, consuming them. Only tool OUTPUTS
     * are scanned: a marker the model copies into its own text or into another tool's input
     * is never expanded. Messages without markers are returned as the same instances.
     */
    fun materialize(messages: List<UIMessage>, conversationId: String?): List<UIMessage> {
        if (messages.none { m -> m.parts.any { it is UIMessagePart.Tool && it.output.any(::hasMarker) } }) {
            return messages
        }
        sweep()
        return messages.map { message ->
            if (message.parts.none { it is UIMessagePart.Tool && it.output.any(::hasMarker) }) return@map message
            message.copy(parts = message.parts.map { part ->
                if (part !is UIMessagePart.Tool || part.output.none(::hasMarker)) return@map part
                part.copy(output = part.output.map { out ->
                    if (out !is UIMessagePart.Text || !hasMarker(out)) out
                    else out.copy(text = MARKER.replace(out.text) { match -> consume(match.groupValues[1], conversationId) })
                })
            })
        }
    }

    private fun hasMarker(part: UIMessagePart) = part is UIMessagePart.Text && PREFIX in part.text

    private fun consume(token: String, conversationId: String?): String {
        val entry = entries.remove(token) ?: return EXPIRED
        return try {
            if (entry.expiresAt < clock() || entry.conversationId != conversationId) EXPIRED
            else String(entry.value)
        } finally {
            entry.value.fill('\u0000')
        }
    }

    private fun sweep() {
        val now = clock()
        entries.entries.removeIf { (_, entry) ->
            (entry.expiresAt < now).also { expired -> if (expired) entry.value.fill('\u0000') }
        }
    }

    /** Emergency stop and tests: forget every outstanding secret. */
    fun clearAll() {
        entries.values.forEach { it.value.fill('\u0000') }
        entries.clear()
    }

    internal fun outstanding(): Int = entries.size
}

/**
 * Plan R15, input side — credentials the model typed into a tool call (SSH password, private
 * key, bot token…) are replaced by `[REDACTED]` once the call has run, before the next
 * request and before the message is persisted as final. Exact key names only, so
 * `max_tokens`, `page_token` and similar are left alone.
 */
object SecretInputRedactor {
    const val REDACTED = "[REDACTED]"

    val SECRET_KEYS = setOf(
        "password", "passphrase", "private_key", "privatekey", "token", "api_key", "apikey",
        "secret", "client_secret", "access_token", "refresh_token",
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** Returns [input] unchanged (same instance) when there is nothing to redact. */
    fun redact(input: String): String {
        if (SECRET_KEYS.none { input.contains(it, ignoreCase = true) }) return input
        val parsed = runCatching { json.parseToJsonElement(input).jsonObject }.getOrNull() ?: return input
        var changed = false
        fun walk(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.mapValues { (key, value) ->
                if (key.lowercase() in SECRET_KEYS && value is JsonPrimitive && value.isString && value.content.isNotEmpty()) {
                    changed = true
                    JsonPrimitive(REDACTED)
                } else {
                    walk(value)
                }
            })
            is JsonArray -> JsonArray(element.map(::walk))
            else -> element
        }
        val result = walk(parsed)
        return if (changed) result.toString() else input
    }
}
