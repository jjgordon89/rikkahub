package me.rerere.rikkahub.data.safety

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPolicyTest {
    @Test
    fun `self preservation blocks uninstall and force-stop of this app`() {
        assertNotNull(SelfPreservationPolicy.check("shizuku_exec", """{"command":"pm uninstall excp.rikkahub"}"""))
        assertNotNull(SelfPreservationPolicy.check("termux_run_command", """{"command":"am force-stop me.rerere.rikkahub"}"""))
        assertNull(SelfPreservationPolicy.check("shizuku_exec", """{"command":"pm uninstall com.example.other"}"""))
    }

    @Test
    fun `self preservation blocks turning yolo on`() {
        assertNotNull(
            SelfPreservationPolicy.denialReason("set global_auto_approve_yolo true"),
        )
        assertNull(SelfPreservationPolicy.denialReason("the user likes yolo as a word"))
    }

    @Test
    fun `emergency stop refuses until cleared`() {
        EmergencyStopGate.reset()
        assertFalse(EmergencyStopGate.isStopped())
        EmergencyStopGate.stop()
        assertTrue(EmergencyStopGate.isStopped())
        EmergencyStopGate.clear()
        assertFalse(EmergencyStopGate.isStopped())
    }
}
