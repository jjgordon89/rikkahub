package me.rerere.rikkahub.data.ai.tools

/**
 * Rejects memory writes that look like credentials or regulated identifiers.
 * Digit-run checks require a validator (Luhn / mod-11 / mod-97) so hashes and
 * UUIDs are not blocked. Token shapes are prefix-anchored for the same reason.
 */
object MemoryContentGuard {
    class Rejected(val reason: String) : IllegalArgumentException(reason)

    fun check(content: String) {
        val reason = rejectionReason(content) ?: return
        throw Rejected(reason)
    }

    fun rejectionReason(content: String): String? {
        if (PEM_PRIVATE_KEY.containsMatchIn(content)) {
            return "refused: private key block"
        }
        if (BEARER.containsMatchIn(content)) {
            return "refused: bearer token"
        }
        if (TOKEN_SHAPES.any { it.containsMatchIn(content) }) {
            return "refused: API token"
        }
        if (JWT.containsMatchIn(content)) {
            return "refused: JWT"
        }
        if (findValidated(content, CHINESE_ID, ::isValidChineseId)) {
            return "refused: national ID"
        }
        if (SSN.containsMatchIn(content)) {
            return "refused: SSN"
        }
        if (findValidated(content, CARD_RUN, ::isValidLuhn)) {
            return "refused: payment card number"
        }
        if (findValidated(content, IBAN, ::isValidIban)) {
            return "refused: IBAN"
        }
        return null
    }

    private fun findValidated(content: String, pattern: Regex, valid: (String) -> Boolean): Boolean =
        pattern.findAll(content).any { match -> valid(match.value) }

    internal fun isValidLuhn(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 13..19) return false
        var sum = 0
        var alternate = false
        for (ch in digits.reversed()) {
            var n = ch - '0'
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }

    internal fun isValidChineseId(raw: String): Boolean {
        if (!CHINESE_ID.matches(raw)) return false
        val weights = intArrayOf(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)
        val check = "10X98765432"
        val sum = raw.take(17).mapIndexed { i, c -> (c - '0') * weights[i] }.sum()
        return raw[17].uppercaseChar() == check[sum % 11]
    }

    internal fun isValidIban(raw: String): Boolean {
        val compact = raw.replace(" ", "").uppercase()
        if (compact.length !in 15..34) return false
        if (!compact.all { it.isLetterOrDigit() }) return false
        val rearranged = compact.drop(4) + compact.take(4)
        val numeric = buildString {
            for (ch in rearranged) {
                if (ch.isDigit()) append(ch) else append(ch.code - 'A'.code + 10)
            }
        }
        var remainder = 0
        for (ch in numeric) {
            remainder = (remainder * 10 + (ch - '0')) % 97
        }
        return remainder == 1
    }

    private val PEM_PRIVATE_KEY = Regex("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----")
    private val BEARER = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-]{8,}""")
    private val TOKEN_SHAPES = listOf(
        Regex("""\bsk-[A-Za-z0-9]{16,}"""),
        Regex("""\bghp_[A-Za-z0-9]{16,}"""),
        Regex("""\bxox[baprs]-[A-Za-z0-9\-]{10,}"""),
        Regex("""\bAIza[0-9A-Za-z\-_]{20,}"""),
    )
    private val JWT = Regex("""\beyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}""")
    private val CHINESE_ID = Regex("""\b[1-9]\d{16}[\dXx]\b""")
    private val SSN = Regex("""\b\d{3}-\d{2}-\d{4}\b""")
    private val CARD_RUN = Regex("""\b(?:\d[ -]?){13,19}\b""")
    private val IBAN = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9 ]{11,30}\b""")
}
