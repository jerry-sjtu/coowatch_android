package com.coowatch.push.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /api/v1/mobile/auth/google` (VERIFIED live endpoint).
 */
@Serializable
data class GoogleAuthRequest(
    @SerialName("id_token") val idToken: String,
    @SerialName("device_id") val deviceId: String = "",
)

/**
 * Request body for `POST /api/v1/mobile/auth/demo` (VERIFIED live endpoint; DEBUG && DEMO_LOGIN only).
 */
@Serializable
data class DemoAuthRequest(
    @SerialName("device_id") val deviceId: String = "",
)

/**
 * Basic member profile returned by auth endpoints.
 */
@Serializable
data class UserSummary(
    val id: String,
    val name: String,
)

/**
 * Response body for `POST /api/v1/mobile/auth/google` and `POST /api/v1/mobile/auth/demo`.
 */
@Serializable
data class AuthSession(
    val token: String,
    @SerialName("expires_at") val expiresAt: String,
    val user: UserSummary,
)

/**
 * Response body for `POST /api/v1/mobile/auth/logout`.
 */
@Serializable
data class LogoutResponse(
    val ok: Boolean,
)

/**
 * Active subscription summary embedded inside [Entitlements].
 * Note: live backend currently returns `subscription: null` until billing is enabled.
 */
@Serializable
data class SubscriptionInfo(
    @SerialName("product_id") val productId: String,
    val status: String,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("auto_renewing") val autoRenewing: Boolean = false,
    val platform: String = "google_play",
) {
    fun isActive(): Boolean {
        return status.equals("active", ignoreCase = true) ||
            status.equals("grace_period", ignoreCase = true) ||
            status.equals("trialing", ignoreCase = true)
    }
}

/**
 * Daily AI custom watch face push quota returned by `GET /api/v1/mobile/me`.
 */
@Serializable
data class AiPushQuota(
    val limit: Int,
    val used: Int,
    val remaining: Int,
)

/**
 * Entitlement state returned by `GET /api/v1/mobile/me` (VERIFIED live structure)
 * and `POST /api/v1/mobile/billing/verify` (PROPOSED).
 */
@Serializable
data class Entitlements(
    val subscription: SubscriptionInfo? = null,
    @SerialName("purchased_listings") val purchasedListings: List<String> = emptyList(),
    @SerialName("purchased_products") val purchasedProducts: List<String> = emptyList(),
    @SerialName("ai_push_quota") val aiPushQuota: AiPushQuota = AiPushQuota(limit = 0, used = 0, remaining = 0),
) {
    fun hasActiveSubscription(): Boolean = subscription?.isActive() == true

    fun canAccessListing(
        listingId: String,
        isFree: Boolean = false,
        productId: String? = null,
    ): Boolean {
        if (isFree) return true
        if (hasActiveSubscription()) return true
        if (purchasedListings.contains(listingId)) return true
        if (!productId.isNullOrBlank() && purchasedProducts.contains(productId)) return true
        return false
    }

    fun canGenerateAiPush(): Boolean = aiPushQuota.remaining > 0
}

/**
 * Response body for `GET /api/v1/mobile/me` (VERIFIED live endpoint).
 */
@Serializable
data class MeResponse(
    val id: String,
    val name: String,
    val entitlements: Entitlements = Entitlements(),
)
