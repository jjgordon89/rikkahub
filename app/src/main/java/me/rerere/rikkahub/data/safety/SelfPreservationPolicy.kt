package me.rerere.rikkahub.data.safety

import kotlinx.serialization.json.JsonObject

/**
 * Code-owned deny list. The agent may not uninstall, force-stop, disable, or clear
 * this app, and may not turn its own approval bypass on. Evaluated before YOLO.
 */
object SelfPreservationPolicy {
    private val OWN_PACKAGES = listOf("excp.rikkahub", "me.rerere.rikkahub")

    fun check(toolName: String, inputJson: String): String? {
        val text = "$toolName $inputJson"
        return denialReason(text)
    }

    fun checkParsed(toolName: String, input: JsonObject): String? {
        val flattened = buildString {
            append(toolName)
            append(' ')
            input.forEach { (key, value) ->
                append(key)
                append('=')
                append(value.toString())
                append(' ')
            }
        }
        return denialReason(flattened)
    }

    internal fun denialReason(text: String): String? {
        val lower = text.lowercase()
        val mentionsSelf = OWN_PACKAGES.any { it in lower }
        if (mentionsSelf && SELF_HARM_COMMAND.any { it in lower }) {
            return "SELF_PROTECTION: the agent may not uninstall, disable, force-stop, or clear its own app"
        }
        if (YOLO_ENABLE.any { it in lower } && (lower.contains("true") || lower.contains("enable") || lower.contains("on"))) {
            return "SAFETY_CONFIGURATION: the agent may not turn YOLO auto-approve on"
        }
        return null
    }

    private val SELF_HARM_COMMAND = listOf(
        "uninstall",
        "force-stop",
        "force stop",
        "pm disable",
        "pm clear",
        "cmd package",
        "disable-user",
    )

    private val YOLO_ENABLE = listOf(
        "global_auto_approve_yolo",
        "i am stupid",
    )
}
