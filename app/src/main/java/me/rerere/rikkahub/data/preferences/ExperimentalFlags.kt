package me.rerere.rikkahub.data.preferences

import android.content.Context
import android.content.SharedPreferences

/**
 * The one registry for experimental, off-by-default behaviour (plan: cross-cutting
 * "Feature-flag mechanism"). SharedPreferences rather than DataStore because the hot
 * paths that read these (tool-call recovery, the context gate) are synchronous.
 *
 * Every flag has a removal milestone; when a flag graduates, delete it here and at its
 * single read site.
 */
object ExperimentalFlags {
    enum class Flag(val key: String, val removeBy: String) {
        /** R8. Recover tool calls written as text. */
        DsmlRecovery("dsml_recovery", "Phase 4 / R17 rebase"),

        /** R11. Prune the provider copy of history to fit the context window. */
        ContextGate("context_gate", "after one release of field data"),

        /** R14. Deliver runtime events as notices instead of interrupting the chat. */
        EventInbox("event_inbox", "one release after landing"),

        /** R17. Run the upstream agent loop (ai/agent) instead of the legacy GenerationLoop. Off by default; dual-path soak. */
        UpstreamAgentLoop("use_upstream_agent_loop", "after one release of dual-path parity"),
    }

    @Volatile
    private var prefs: SharedPreferences? = null
    private val overrides = java.util.concurrent.ConcurrentHashMap<Flag, Boolean>()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("experimental_flags", Context.MODE_PRIVATE)
        }
    }

    fun isEnabled(flag: Flag): Boolean =
        overrides[flag] ?: prefs?.getBoolean(flag.key, false) ?: false

    fun set(flag: Flag, enabled: Boolean) {
        val p = prefs
        if (p == null) overrides[flag] = enabled else p.edit().putBoolean(flag.key, enabled).apply()
    }

    /** For bug reports: every flag and its current value. */
    fun snapshot(): Map<String, Boolean> = Flag.entries.associate { it.key to isEnabled(it) }

    /** Test-only. */
    internal fun resetForTest() {
        prefs = null
        overrides.clear()
    }
}
