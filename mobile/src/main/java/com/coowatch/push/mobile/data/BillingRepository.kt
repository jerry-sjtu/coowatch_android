package com.coowatch.push.mobile.data

import android.app.Activity
import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.core.model.BillingProduct
import com.coowatch.push.core.model.BillingVerifyRequest
import com.coowatch.push.core.model.BillingVerifyResponse
import com.coowatch.push.core.model.Entitlements
import com.coowatch.push.mobile.billing.PlayBillingEvent
import com.coowatch.push.mobile.billing.PlayBillingManager
import com.coowatch.push.mobile.billing.PlayPurchasePayload
import kotlinx.coroutines.flow.SharedFlow

/**
 * Coordinates Google Play Billing with backend entitlement verification.
 *
 * Security invariant: client-side Play purchase callbacks NEVER unlock watch faces directly.
 * Every purchase token is sent to `POST /api/v1/mobile/billing/verify` first, and Play
 * acknowledgement is performed ONLY after the backend returns `verified = true`.
 */
class BillingRepository(
    private val apiClient: CoowatchApiClient,
    private val billingManager: PlayBillingManager,
    private val authRepository: AuthRepository,
) {
    val billingEvents: SharedFlow<PlayBillingEvent> = billingManager.events

    /**
     * Loads sellable products from the backend and enriches their price labels with live
     * localized pricing from Google Play Billing when available.
     */
    suspend fun loadProducts(): Result<List<BillingProduct>> = runCatching {
        val backendProducts = apiClient.getBillingProducts().products
        val subIds = backendProducts.filter { it.isSubscription() }.map { it.productId }
        val inAppIds = backendProducts.filterNot { it.isSubscription() }.map { it.productId }

        if (subIds.isNotEmpty() || inAppIds.isNotEmpty()) {
            // Do not fail catalog display if Play Billing is unavailable on an emulator.
            runCatching { billingManager.queryProductDetails(subIds, inAppIds) }
        }

        backendProducts.map { product ->
            val playPrice = billingManager.formattedPrice(product.productId)
            if (playPrice != null) product.copy(priceLabel = playPrice) else product
        }
    }

    suspend fun launchPurchase(
        activity: Activity,
        product: BillingProduct,
    ): Result<Unit> {
        return billingManager.launchPurchaseFlow(
            activity = activity,
            productId = product.productId,
            productType = if (product.isSubscription()) {
                PlayBillingManager.PRODUCT_TYPE_SUBS
            } else {
                PlayBillingManager.PRODUCT_TYPE_INAPP
            },
        )
    }

    suspend fun launchPurchaseById(
        activity: Activity,
        productId: String,
        isSubscription: Boolean,
    ): Result<Unit> {
        return billingManager.launchPurchaseFlow(
            activity = activity,
            productId = productId,
            productType = if (isSubscription) {
                PlayBillingManager.PRODUCT_TYPE_SUBS
            } else {
                PlayBillingManager.PRODUCT_TYPE_INAPP
            },
        )
    }

    /**
     * Verifies a Google Play purchase against the Coowatch backend, updates cached entitlements,
     * and acknowledges the purchase with Google Play ONLY if backend verification succeeds.
     */
    suspend fun verifyAndAcknowledge(purchase: PlayPurchasePayload): Result<BillingVerifyResponse> {
        if (purchase.purchaseState != PlayBillingManager.PURCHASE_STATE_PURCHASED) {
            return Result.failure(
                IllegalStateException("Purchase is pending completion in Google Play."),
            )
        }
        return runCatching {
            val response = apiClient.verifyPurchase(
                BillingVerifyRequest(
                    purchaseToken = purchase.purchaseToken,
                    productId = purchase.productId,
                    type = purchase.productType,
                    packageName = "com.coowatch.push",
                ),
            )
            if (!response.verified) {
                throw IllegalStateException(
                    response.message ?: "Purchase could not be verified by the server.",
                )
            }
            authRepository.updateEntitlements(response.entitlements)

            if (!purchase.isAcknowledged) {
                billingManager.acknowledgePurchase(purchase.purchaseToken).getOrThrow()
            }
            response
        }
    }

    /**
     * Queries all active Google Play subscriptions and owned products, re-verifies each with
     * the backend, and refreshes `/me` entitlements.
     */
    suspend fun restorePurchases(): Result<Entitlements> = runCatching {
        val activePurchases = billingManager.queryActivePurchases().getOrThrow()
        var latestEntitlements = authRepository.authState.value.entitlements
        var firstError: Throwable? = null

        for (purchase in activePurchases) {
            verifyAndAcknowledge(purchase)
                .onSuccess { response -> latestEntitlements = response.entitlements }
                .onFailure { err -> if (firstError == null) firstError = err }
        }

        val me = authRepository.refreshMe()
        if (me.isSuccess) {
            latestEntitlements = me.getOrThrow().entitlements
        } else if (firstError != null) {
            throw firstError!!
        }

        latestEntitlements
    }

    companion object {
        /**
         * Pure helper for entitlement checks matching backend semantics.
         */
        fun canAccessCatalogItem(
            entitlements: Entitlements,
            listingId: String,
            isFree: Boolean,
            productId: String?,
            serverEntitledFlag: Boolean = false,
        ): Boolean {
            if (isFree || serverEntitledFlag) return true
            return entitlements.canAccessListing(
                listingId = listingId,
                isFree = isFree,
                productId = productId,
            )
        }
    }
}
