package com.coowatch.push.core.crypto

import java.security.MessageDigest

/**
 * Pure JVM SHA-256 helpers used before transferring and installing watch face APKs.
 */
object Sha256 {
    private const val HEX_LENGTH = 64
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    /**
     * Computes lowercase hexadecimal SHA-256 digest of [bytes].
     */
    fun hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    /**
     * Returns true if [hex] is a 64-character valid hexadecimal string (ignoring surrounding whitespace).
     */
    fun isValidHex(hex: String): Boolean {
        val normalized = hex.trim()
        if (normalized.length != HEX_LENGTH) return false
        return normalized.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    /**
     * Compares the SHA-256 digest of [bytes] with [expectedHex] using constant-time byte equality.
     */
    fun matches(bytes: ByteArray, expectedHex: String): Boolean {
        val normalized = expectedHex.trim().lowercase()
        if (!isValidHex(normalized)) return false
        val actual = hex(bytes)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            normalized.toByteArray(Charsets.US_ASCII),
        )
    }
}
