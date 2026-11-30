package me.rerere.rikkahub.data.ai.tools

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart

/**
 * Plan R26 — expose a smaller tool set when the user's text clearly names a group.
 *
 * Rules:
 *  - Until a conversation narrows, every enabled tool is exposed.
 *  - Narrowing only grows within a conversation, so the exposed set (and the cached
 *    prompt prefix) is stable between steps.
 *  - [REQUEST_TOOLS_NAME] lets the model load another group, or `all`, on the next step.
 *  - The planner only filters the tools the user enabled. It never adds one.
 */
object ToolExposurePlanner {
    const val REQUEST_TOOLS_NAME = "request_tools"
    const val ALL_GROUP = "all"

    private class State {
        val groups: MutableSet<String> = ConcurrentHashMap.newKeySet()
        @Volatile var exposeAll: Boolean = false
    }

    private val states = ConcurrentHashMap<Uuid, State>()

    private val GROUP_KEYWORDS = mapOf(
        "shell" to listOf("shell", "termux", "ssh", "command"),
        "files" to listOf("file", "folder", "directory"),
        "screen" to listOf("screen", "tap", "click", "notification"),
        "web" to listOf("web", "search", "browser", "url"),
    )

    private val GROUP_PREFIXES = mapOf(
        "shell" to listOf("termux_", "ssh_", "shizuku_", "workspace_shell"),
        "files" to listOf("read_file", "write_", "list_files", "file_"),
        "screen" to listOf("tap", "swipe", "click_", "notification", "window_tree"),
        "web" to listOf("search_web", "fetch_", "browser_"),
    )

    private val ALWAYS = setOf("ask_user", "time_info", REQUEST_TOOLS_NAME)

    val groupNames: List<String> get() = GROUP_KEYWORDS.keys.toList()

    /** Record any groups [query] names. Call once per user turn, before the loop. */
    fun observeQuery(conversationId: Uuid?, query: String) {
        if (conversationId == null) return
        val matched = GROUP_KEYWORDS.filter { (_, words) ->
            words.any { query.contains(it, ignoreCase = true) }
        }.keys
        if (matched.isEmpty()) return
        states.getOrPut(conversationId) { State() }.groups += matched
    }

    fun isNarrowed(conversationId: Uuid?): Boolean {
        val state = conversationId?.let { states[it] } ?: return false
        return !state.exposeAll && state.groups.isNotEmpty()
    }

    /** Returns the new exposed groups, or null if [group] is not a known group. */
    fun grow(conversationId: Uuid, group: String): Set<String>? {
        val state = states.getOrPut(conversationId) { State() }
        when (group) {
            ALL_GROUP -> state.exposeAll = true
            in GROUP_KEYWORDS -> state.groups += group
            else -> return null
        }
        return if (state.exposeAll) setOf(ALL_GROUP) else state.groups.toSet()
    }

    /** Names from [toolNames] to expose this step. Never returns a name not in [toolNames]. */
    fun exposed(conversationId: Uuid?, toolNames: List<String>): List<String> {
        if (!isNarrowed(conversationId)) {
            return toolNames.filter { it != REQUEST_TOOLS_NAME }
        }
        val prefixes = states.getValue(conversationId!!).groups.flatMap { GROUP_PREFIXES[it].orEmpty() }
        val kept = toolNames.filter { name -> name in ALWAYS || prefixes.any { name.startsWith(it) } }
        // A filter that leaves only the always-on helpers would strand the model; expose all.
        return if (kept.all { it in ALWAYS }) toolNames.filter { it != REQUEST_TOOLS_NAME } else kept
    }

    /** Back-compat convenience: observe [query] then return the exposed names. */
    fun select(conversationId: Uuid?, toolNames: List<String>, query: String): List<String> {
        observeQuery(conversationId, query)
        return exposed(conversationId, toolNames)
    }

    fun clear(conversationId: Uuid) {
        states.remove(conversationId)
    }

    /** The meta-tool. Only shown to the model once a conversation has narrowed. */
    fun requestToolsTool(conversationId: Uuid): Tool = Tool(
        name = REQUEST_TOOLS_NAME,
        description = "Load another group of the tools the user already enabled. Some tools are " +
            "hidden this turn to save context. Groups: ${groupNames.joinToString()}, or '$ALL_GROUP'. " +
            "The tools appear on your next step.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("group") {
                        put("type", "string")
                        putJsonArray("enum") {
                            (groupNames + ALL_GROUP).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                        }
                    }
                },
                required = listOf("group"),
            )
        },
        execute = { input: JsonElement ->
            val group = input.jsonObject["group"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val result = grow(conversationId, group)
            val body = if (result == null) {
                buildJsonObject {
                    put("error", "unknown_group")
                    putJsonArray("groups") {
                        (groupNames + ALL_GROUP).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                }
            } else {
                buildJsonObject {
                    put("ok", true)
                    put("exposed", buildJsonArray { result.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                    put("note", "The requested tools are available from your next step.")
                }
            }
            listOf(UIMessagePart.Text(body.toString()))
        },
    )
}
