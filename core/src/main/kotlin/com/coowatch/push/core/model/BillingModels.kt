package com.coowatch.push.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Google Play Billing product type matching Play BillingClient.ProductType values.
 */
enum class BillingProductType(val wireValue: String) {
    SUBS("subs"),
    INAPP("inapp"),
}

/**
 * Purchasable product returned by `GET /api/v1/mobile/billing/products` (PROPOSED).
 */
@Serializable
data class BillingProduct(
    @SerialName("product_id") val productId: String,
    val type: String,
    val title: String,
    val description: String = "",
    @SerialName("price_label") val priceLabel: String? = null,
    val period: String? = null,
    @SerialName("listing_id") val listingId: String? = null,
    val badge: String? = null,
) {
    fun isSubscription(): Boolean = type.equals(BillingProductType.SUBS.wireValue, ignoreCase = true)
}

/**
 * Response body for `GET /api/v1/mobile/billing/products` (PROPOSED).
 */
@Serializable
data class BillingProductsResponse(
    val products: List<BillingProduct> = emptyList(),
)

/**
 * Request body for `POST /api/v1/mobile/billing/verify` (PROPOSED).
 */
@Serializable
data class BillingVerifyRequest(
    @SerialName("purchase_token") val purchaseToken: String,
    @SerialName("product_id") val productId: String,
    val type: String,
    @SerialName("package_name") val packageName: String? = null,
)

/**
 * Response body for `POST /api/v1/mobile/billing/verify` (PROPOSED).
 */
@Serializable
data class BillingVerifyResponse(
    val verified: Boolean,
    val entitlements: Entitlements,
    val message: String? = null,
)
