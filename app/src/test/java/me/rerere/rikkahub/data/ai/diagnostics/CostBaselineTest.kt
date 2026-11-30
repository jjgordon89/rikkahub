package me.rerere.rikkahub.data.ai.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CostBaselineTest {
    @Test
    fun `phase zero benchmarks cover the four required shapes`() {
        val estimates = phaseZeroBenchmarkEstimates()
        assertEquals(
            listOf("short-chat", "20-step-tool-run", "workflow-run", "sub-agent-run"),
            estimates.map { it.first },
        )
        estimates.forEach { (name, breakdown) ->
            assertTrue("$name should estimate some input", breakdown.estimatedInputTokens > 0)
        }
        val toolRun = estimates.first { it.first == "20-step-tool-run" }.second
        assertTrue(toolRun.toolOutputChars > toolRun.systemChars)
        assertTrue(toolRun.toolSchemaChars > 0)
    }
}
