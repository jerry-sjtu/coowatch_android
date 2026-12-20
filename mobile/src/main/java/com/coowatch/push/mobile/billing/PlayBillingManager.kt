package com.coowatch.push.mobile.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Events emitted by [PlayBillingManager] for repository verification and UI feedback.
 */
sealed interface PlayBillingEvent {
    /**
     * One or more purchases completed in Google Play.
     * IMPORTANT: Acknowledgement is intentionally deferred until backend verification succeeds.
     */
    data class PurchasesReceived(val purchases: List<PlayPurchasePayload>) : PlayBillingEvent

    /** User canceled the Play billing sheet. */
    data object UserCanceled : PlayBillingEvent

    /** Non-cancel Play billing failure. */
    data class Error(val responseCode: Int, val message: String) : PlayBillingEvent
}

/**
 * Lightweight, testable representation of a Google Play purchase sent to the backend for
 * authoritative verification and entitlement grant.
 */
data class PlayPurchasePayload(
    val purchaseToken: String,
    val productId: String,
    val productType: String, // "subs" or "inapp"
    val orderId: String?,
    val isAcknowledged: Boolean,
    val purchaseState: Int,
)

/**
 * Wrapper around Google Play Billing Library v7+ supporting:
 * - Monthly & yearly subscriptions ([BillingClient.ProductType.SUBS])
 * - One-time featured watch face purchases ([BillingClient.ProductType.INAPP])
 * - Deferring acknowledgement until the Coowatch backend confirms entitlement
 * - Restoring active purchases on demand
 */
class PlayBillingManager(context: Context) {

    private val appContext = context.applicationContext

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _events = MutableSharedFlow<PlayBillingEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<PlayBillingEvent> = _events.asSharedFlow()

    private val productDetailsCache = mutableMapOf<String, ProductDetails>()
    private val productTypeCache = mutableMapOf<String, String>()

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val payloads = purchases.orEmpty().mapNotNull { purchase ->
                    val productId = purchase.products.firstOrNull() ?: return@mapNotNull null
                    val type = productTypeCache[productId] ?: BillingClient.ProductType.INAPP
                    PlayPurchasePayload(
                        purchaseToken = purchase.purchaseToken,
                        productId = productId,
                        productType = type,
                        orderId = purchase.orderId,
                        isAcknowledged = purchase.isAcknowledged,
                        purchaseState = purchase.purchaseState,
                    )
                }
                if (payloads.isNotEmpty()) {
                    _events.tryEmit(PlayBillingEvent.PurchasesReceived(payloads))
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _events.tryEmit(PlayBillingEvent.UserCanceled)
            }

            else -> {
                _events.tryEmit(
                    PlayBillingEvent.Error(
                        responseCode = billingResult.responseCode,
                        message = billingResult.debugMessage.ifBlank {
                            "Google Play Billing error (${billingResult.responseCode})"
                        },
                    ),
                )
            }
        }
    }

    private val pendingPurchasesParams = PendingPurchasesParams.newBuilder()
        .enableOneTimeProducts()
        .enablePrepaidPlans()
        .build()

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(pendingPurchasesParams)
        .build()

    /**
     * Establishes a connection to Google Play Billing. Safe to call repeatedly.
     */
    suspend fun ensureConnected(): Result<Unit> {
        if (billingClient.isReady) {
            _isConnected.value = true
            return Result.success(Unit)
        }
        return suspendCancellableCoroutine { cont ->
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        _isConnected.value = true
                        if (cont.isActive) cont.resume(Result.success(Unit))
                    } else {
                        _isConnected.value = false
                        val error = IllegalStateException(
                            "Billing setup failed (${result.responseCode}): ${result.debugMessage}",
                        )
                        if (cont.isActive) cont.resume(Result.failure(error))
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _isConnected.value = false
                }
            })
        }
    }

    /**
     * Queries Google Play for product details (both subscriptions and one-time products).
     */
    suspend fun queryProductDetails(
        subscriptionIds: List<String>,
        oneTimeProductIds: List<String>,
    ): Result<Map<String, ProductDetails>> {
        val connected = ensureConnected()
        if (connected.isFailure) return Result.failure(connected.exceptionOrNull()!!)

        if (subscriptionIds.isNotEmpty()) {
            queryType(subscriptionIds, BillingClient.ProductType.SUBS)
                .getOrElse { return Result.failure(it) }
                .forEach { details ->
                    productDetailsCache[details.productId] = details
                    productTypeCache[details.productId] = BillingClient.ProductType.SUBS
                }
        }

        if (oneTimeProductIds.isNotEmpty()) {
            queryType(oneTimeProductIds, BillingClient.ProductType.INAPP)
                .getOrElse { return Result.failure(it) }
                .forEach { details ->
                    productDetailsCache[details.productId] = details
                    productTypeCache[details.productId] = BillingClient.ProductType.INAPP
                }
        }

        return Result.success(productDetailsCache.toMap())
    }

    private suspend fun queryType(
        productIds: List<String>,
        productType: String,
    ): Result<List<ProductDetails>> = suspendCancellableCoroutine { cont ->
        val products = productIds.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(productType)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                if (cont.isActive) cont.resume(Result.success(detailsList))
            } else {
                val err = IllegalStateException(
                    "Product query failed (${result.responseCode}): ${result.debugMessage}",
                )
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }
    }

    /**
     * Launches the Google Play purchase sheet for a subscription or one-time product.
     *
     * @param offerToken Optional base-plan/offer token for subscriptions; if null, the first
     * available offer token is selected.
     */
    suspend fun launchPurchaseFlow(
        activity: Activity,
        productId: String,
        productType: String,
        offerToken: String? = null,
    ): Result<Unit> {
        val connected = ensureConnected()
        if (connected.isFailure) return Result.failure(connected.exceptionOrNull()!!)

        val details = productDetailsCache[productId] ?: run {
            val queryResult = when (productType) {
                BillingClient.ProductType.SUBS -> queryProductDetails(listOf(productId), emptyList())
                else -> queryProductDetails(emptyList(), listOf(productId))
            }
            queryResult.getOrElse { return Result.failure(it) }[productId]
        } ?: return Result.failure(
            IllegalArgumentException("Product not available in Google Play: $productId"),
        )

        productTypeCache[productId] = productType

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)

        if (productType == BillingClient.ProductType.SUBS) {
            val resolvedToken = offerToken
                ?: details.subscriptionOfferDetails?.firstOrNull()?.offerToken
                ?: return Result.failure(
                    IllegalStateException("No active subscription offer found for $productId"),
                )
            productParamsBuilder.setOfferToken(resolvedToken)
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        return if (result.responseCode == BillingClient.BillingResponseCode.OK) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException(
                    "Unable to launch billing flow (${result.responseCode}): ${result.debugMessage}",
                ),
            )
        }
    }

    /**
     * Queries all active subscriptions and owned one-time products for restore/re-sync.
     */
    suspend fun queryActivePurchases(): Result<List<PlayPurchasePayload>> {
        val connected = ensureConnected()
        if (connected.isFailure) return Result.failure(connected.exceptionOrNull()!!)

        val subs = queryPurchasesByType(BillingClient.ProductType.SUBS)
            .getOrElse { return Result.failure(it) }
        val inApps = queryPurchasesByType(BillingClient.ProductType.INAPP)
            .getOrElse { return Result.failure(it) }

        return Result.success(subs + inApps)
    }

    private suspend fun queryPurchasesByType(
        productType: String,
    ): Result<List<PlayPurchasePayload>> = suspendCancellableCoroutine { cont ->
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(productType)
            .build()

        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val mapped = purchases.mapNotNull { purchase ->
                    val productId = purchase.products.firstOrNull() ?: return@mapNotNull null
                    productTypeCache[productId] = productType
                    PlayPurchasePayload(
                        purchaseToken = purchase.purchaseToken,
                        productId = productId,
                        productType = productType,
                        orderId = purchase.orderId,
                        isAcknowledged = purchase.isAcknowledged,
                        purchaseState = purchase.purchaseState,
                    )
                }
                if (cont.isActive) cont.resume(Result.success(mapped))
            } else {
                val err = IllegalStateException(
                    "Query purchases failed (${result.responseCode}): ${result.debugMessage}",
                )
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }
    }

    /**
     * Acknowledges a purchase ONLY after the Coowatch backend has verified the token and
     * granted the user's entitlement.
     */
    suspend fun acknowledgePurchase(purchaseToken: String): Result<Unit> {
        val connected = ensureConnected()
        if (connected.isFailure) return Result.failure(connected.exceptionOrNull()!!)

        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchaseToken)
            .build()

        return suspendCancellableCoroutine { cont ->
            billingClient.acknowledgePurchase(params) { result ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                } else {
                    val err = IllegalStateException(
                        "Acknowledge purchase failed (${result.responseCode}): ${result.debugMessage}",
                    )
                    if (cont.isActive) cont.resume(Result.failure(err))
                }
            }
        }
    }

    /** Returns cached formatted price for a Google Play product ID if loaded. */
    fun formattedPrice(productId: String): String? {
        val details = productDetailsCache[productId] ?: return null
        return details.oneTimePurchaseOfferDetails?.formattedPrice
            ?: details.subscriptionOfferDetails
                ?.firstOrNull()
                ?.pricingPhases
                ?.pricingPhaseList
                ?.firstOrNull()
                ?.formattedPrice
    }

    fun close() {
        _isConnected.value = false
        billingClient.endConnection()
    }

    companion object {
        const val PRODUCT_TYPE_SUBS = BillingClient.ProductType.SUBS
        const val PRODUCT_TYPE_INAPP = BillingClient.ProductType.INAPP
        const val PURCHASE_STATE_PURCHASED = Purchase.PurchaseState.PURCHASED
    }
}
