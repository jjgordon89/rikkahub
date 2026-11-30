package me.rerere.rikkahub.data.safety

import java.io.File

/** One runtime's report after an emergency stop. A failure is a line, not a swallowed boolean. */
data class EmergencyStopReport(val name: String, val detail: String)

object EmergencyStopFiles {
    fun flag(filesDir: File) = File(filesDir, "emergency_stop")

    fun restore(filesDir: File) {
        if (flag(filesDir).exists()) EmergencyStopGate.stop()
    }

    fun persist(filesDir: File, stopped: Boolean) {
        val file = flag(filesDir)
        if (stopped) file.writeText("1") else file.delete()
    }
}
