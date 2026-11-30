package me.rerere.rikkahub.data.ai.tools

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryContentGuardTest {
    @Test
    fun `rejects validated secrets and identifiers`() {
        val rejected = listOf(
            "card 4111111111111111",
            "ssn 123-45-6789",
            "-----BEGIN OPENSSH PRIVATE KEY-----\nabc\n-----END OPENSSH PRIVATE KEY-----",
            "token sk-abcdefghijklmnopqrstuvwxyz",
            "ghp_abcdefghijklmnopqrstuvwxyz",
            "Bearer abcdefghijklmnop",
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.signature12",
            "GB82WEST12345698765432",
        )
        rejected.forEach { sample ->
            assertNotNull(sample, MemoryContentGuard.rejectionReason(sample))
        }
    }

    @Test
    fun `accepts hashes uuids and luhn-invalid digit runs`() {
        val accepted = listOf(
            "sha 0123456789abcdef0123456789abcdef01234567",
            "id 550e8400-e29b-41d4-a716-446655440000",
            "digits 1234567890123456",
            "the user prefers dark mode",
        )
        accepted.forEach { sample ->
            assertNull(sample, MemoryContentGuard.rejectionReason(sample))
        }
    }

    @Test
    fun `luhn accepts a known test card and rejects a near miss`() {
        assertTrue(MemoryContentGuard.isValidLuhn("4111111111111111"))
        assertTrue(!MemoryContentGuard.isValidLuhn("4111111111111112"))
    }
}
