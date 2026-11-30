package me.rerere.rikkahub.data.safety

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Durable-enough kill switch for the current process. A stopped gate refuses new tool
 * execution and new sub-agent dispatch until [clear] is called by a user action.
 * Persistence across process death is a file written by the caller that owns a Context;
 * this object is the check every runtime can see without a DataStore read on the hot path.
 */
object EmergencyStopGate {
    private val stopped = AtomicBoolean(false)

    fun isStopped(): Boolean = stopped.get()

    fun stop() {
        stopped.set(true)
    }

    fun clear() {
        stopped.set(false)
    }

    /** Test-only. */
    internal fun reset() {
        stopped.set(false)
    }
}
