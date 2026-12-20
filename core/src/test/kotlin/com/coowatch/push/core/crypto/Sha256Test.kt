package com.coowatch.push.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Sha256Test {

    @Test
    fun `hex computes NIST test vector for abc`() {
        val digest = Sha256.hex("abc".toByteArray(Charsets.UTF_8))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            digest,
        )
    }

    @Test
    fun `hex computes empty byte array digest`() {
        val digest = Sha256.hex(ByteArray(0))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            digest,
        )
    }

    @Test
    fun `matches accepts uppercase and surrounding whitespace`() {
        val bytes = "coowatch-apk".toByteArray(Charsets.UTF_8)
        val expectedUpper = "  ${Sha256.hex(bytes).uppercase()}  "
        assertTrue(Sha256.matches(bytes, expectedUpper))
    }

    @Test
    fun `matches rejects tampered bytes and malformed hex`() {
        val bytes = "coowatch-apk".toByteArray(Charsets.UTF_8)
        val validDigest = Sha256.hex(bytes)

        assertFalse(Sha256.matches("tampered-apk".toByteArray(Charsets.UTF_8), validDigest))
        assertFalse(Sha256.matches(bytes, "short"))
        assertFalse(Sha256.matches(bytes, "z".repeat(64)))
        assertFalse(Sha256.isValidHex("not-a-sha256"))
    }
}
