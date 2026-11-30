package me.rerere.rikkahub.data.ai

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Test

class EmptyToolOutputTest {
    @Test
    fun `blank tool output becomes the canonical placeholder`() {
        val normalized = normalizeEmptyToolOutput(listOf(UIMessagePart.Text("   ")))
        assertEquals(listOf(UIMessagePart.Text(EMPTY_TOOL_OUTPUT)), normalized)
        assertEquals(
            listOf(UIMessagePart.Text(EMPTY_TOOL_OUTPUT)),
            normalizeEmptyToolOutput(emptyList()),
        )
    }

    @Test
    fun `non-empty text and non-text parts are left alone`() {
        val text = listOf(UIMessagePart.Text("ok"))
        assertEquals(text, normalizeEmptyToolOutput(text))
        val image = listOf(UIMessagePart.Image("file://shot"))
        assertEquals(image, normalizeEmptyToolOutput(image))
    }
}
