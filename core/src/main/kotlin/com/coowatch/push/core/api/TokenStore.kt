package com.coowatch.push.core.api

/**
 * Abstraction for persisting the mobile member Bearer token issued by
 * `/api/v1/mobile/auth/google` or `/api/v1/mobile/auth/demo`.
 *
 * The `:mobile` app provides an Android Keystore-backed implementation.
 */
interface TokenStore {
    fun getToken(): String?
    fun saveToken(token: String, expiresAt: String? = null)
    fun clear()
}

/**
 * Simple in-memory [TokenStore] suitable for unit tests and previews.
 */
class InMemoryTokenStore(
    @Volatile private var token: String? = null,
    @Volatile private var expiresAt: String? = null,
) : TokenStore {
    override fun getToken(): String? = token

    fun getExpiresAt(): String? = expiresAt

    override fun saveToken(token: String, expiresAt: String?) {
        this.token = token
        this.expiresAt = expiresAt
    }

    override fun clear() {
        token = null
        expiresAt = null
    }
}
