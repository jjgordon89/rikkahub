package me.rerere.rikkahub.data.security

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EphemeralSecretsTest {
    @After
    fun reset() {
        EphemeralSecrets.clearAll()
        EphemeralSecrets.clock = System::currentTimeMillis
    }

    private fun toolMessage(output: String, input: String = "{}") = UIMessage(
        role = MessageRole.ASSISTANT,
        parts = listOf(
            UIMessagePart.Tool(
                toolCallId = "c1",
                toolName = "keystore_decrypt",
                input = input,
                output = listOf(UIMessagePart.Text(output)),
            )
        ),
    )

    private fun outputOf(messages: List<UIMessage>) =
        ((messages.single().parts.single() as UIMessagePart.Tool).output.single() as UIMessagePart.Text).text

    @Test
    fun `secret reaches exactly one request and is never stored`() {
        val placeholder = EphemeralSecrets.issue("conv", "c2VjcmV0".toCharArray())
        assertTrue(placeholder.startsWith("[SECRET_REVEALED:"))
        val stored = listOf(toolMessage("""{"plaintext_b64":"$placeholder"}"""))

        val first = EphemeralSecrets.materialize(stored, "conv")
        assertEquals("""{"plaintext_b64":"c2VjcmV0"}""", outputOf(first))
        assertTrue(outputOf(stored).contains("SECRET_REVEALED")) // persisted copy untouched

        val second = EphemeralSecrets.materialize(stored, "conv")
        assertTrue(outputOf(second).contains(EphemeralSecrets.EXPIRED))
        assertEquals(0, EphemeralSecrets.outstanding())
    }

    @Test
    fun `another conversation cannot redeem the token`() {
        val placeholder = EphemeralSecrets.issue("conv-a", "x".toCharArray())
        val out = EphemeralSecrets.materialize(listOf(toolMessage(placeholder)), "conv-b")
        assertEquals(EphemeralSecrets.EXPIRED, outputOf(out))
    }

    @Test
    fun `token expires after the ttl`() {
        var now = 1_000L
        EphemeralSecrets.clock = { now }
        val placeholder = EphemeralSecrets.issue("conv", "x".toCharArray())
        now += EphemeralSecrets.TTL_MS + 1
        assertEquals(EphemeralSecrets.EXPIRED, outputOf(EphemeralSecrets.materialize(listOf(toolMessage(placeholder)), "conv")))
    }

    @Test
    fun `markers outside tool outputs are never expanded`() {
        val placeholder = EphemeralSecrets.issue("conv", "x".toCharArray())
        val echoed = listOf(
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("leak: $placeholder"))),
            toolMessage(output = "ok", input = """{"command":"echo $placeholder"}"""),
        )
        val out = EphemeralSecrets.materialize(echoed, "conv")
        assertEquals(echoed, out)
        assertEquals(1, EphemeralSecrets.outstanding())
    }

    @Test
    fun `requests without markers are passed through as the same list`() {
        val plain = listOf(toolMessage("""{"ok":true}"""))
        assertSame(plain, EphemeralSecrets.materialize(plain, "conv"))
    }

    @Test
    fun `issue zeroes the caller's buffer`() {
        val buffer = "secret".toCharArray()
        EphemeralSecrets.issue("conv", buffer)
        assertTrue(buffer.all { it == '\u0000' })
    }

    @Test
    fun `redactor removes credential values only`() {
        val input = """{"host":"h","password":"hunter2","nested":{"private_key":"-----BEGIN","max_tokens":5},"page_token":"p"}"""
        val out = SecretInputRedactor.redact(input)
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("BEGIN"))
        assertTrue(out.contains("\"max_tokens\":5"))
        assertTrue(out.contains("\"page_token\":\"p\""))
        assertTrue(out.contains("\"host\":\"h\""))
    }

    @Test
    fun `redactor leaves clean or non-json input as the same instance`() {
        val clean = """{"command":"ls"}"""
        assertSame(clean, SecretInputRedactor.redact(clean))
        val notJson = "password=hunter2"
        assertSame(notJson, SecretInputRedactor.redact(notJson))
        val emptyPassword = """{"password":""}"""
        assertSame(emptyPassword, SecretInputRedactor.redact(emptyPassword))
    }
}
