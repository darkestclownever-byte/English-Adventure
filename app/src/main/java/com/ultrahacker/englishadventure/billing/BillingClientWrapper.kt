package com.ultrahacker.englishadventure.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.annotation.MainThread
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Wrapper around [BillingClient] for the English Adventure app.
 * Handles connection lifecycle and provides coroutine-friendly APIs for billing operations.
 *
 * Key features for PBL 9.1.0:
 * - Automatic service reconnection (enabled via enableAutoServiceReconnection)
 * - Pending purchases enabled for one-time products
 * - Uses Kotlin extensions (KTX) for suspend functions
 */
class BillingClientWrapper(
    private val context: Context,
    private val onPurchasesUpdated: (BillingResult, List<Purchase>?) -> Unit
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var client: BillingClient? = null

    /** StateFlow for purchase updates observed externally. */
    private val _purchaseUpdates = MutableStateFlow<List<Purchase>>(emptyList())
    val purchaseUpdates: StateFlow<List<Purchase>> = _purchaseUpdates.asStateFlow()

    /**
     * Initializes the BillingClient and starts the connection.
     */
    @MainThread
    fun initialize() {
        client = BillingClient.newBuilder(context.applicationContext)
            .setListener(PurchasesUpdatedListener { billingResult, purchases ->
                onPurchasesUpdated(billingResult, purchases)
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _purchaseUpdates.value = purchases ?: emptyList()
                }
            })
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build()

        client?.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    // Connection ready
                }
            }

            override fun onBillingServiceDisconnected() {
                // Library handles automatic reconnection
            }
        })
    }

    /**
     * Ends the connection to Google Play.
     */
    @MainThread
    fun endConnection() {
        client?.endConnection()
    }

    /**
     * Checks if the BillingClient is ready to make requests.
     */
    fun isReady(): Boolean = client?.isReady == true

    /**
     * Queries product details for the given product IDs.
     * Returns a Result containing the list of product details or an error.
     */
    suspend fun queryProductDetails(productIds: List<String>): Result<List<ProductDetails>> {
        if (!isReady()) {
            return Result.failure(Exception("BillingClient not ready"))
        }

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                productIds.map { id ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(id)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                }
            )
            .build()

        return try {
            val result = kotlinx.coroutines.suspendCancellableCoroutine<List<ProductDetails>> { cont ->
                client?.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(productDetailsResult?.productDetailsList ?: emptyList())
                    } else {
                        cont.resumeWithException(
                            Exception("queryProductDetails failed: ${billingResult.debugMessage}")
                        )
                    }
                } ?: cont.resumeWithException(Exception("BillingClient is null"))
            }
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Launches the billing flow for a product detail.
     * Returns a BillingResult indicating success or failure.
     */
    @MainThread
    fun launchPurchaseFlow(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String
    ): BillingResult {
        if (!isReady()) {
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offerToken)
                        .build()
                )
            )
            .build()

        return client?.launchBillingFlow(activity, flowParams) ?: BillingResult.newBuilder()
            .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
            .build()
    }

    /**
     * Acknowledges a purchase (for non-consumables like avatar unlocks).
     * Returns a BillingResult indicating success or failure.
     */
    suspend fun acknowledgePurchase(purchaseToken: String): BillingResult {
        if (!isReady()) {
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchaseToken)
            .build()

        return try {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                client?.acknowledgePurchase(params) { billingResult ->
                    cont.resume(billingResult)
                } ?: cont.resume(
                    BillingResult.newBuilder()
                        .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                        .build()
                )
            }
        } catch (e: Exception) {
            Log.e("BillingClientWrapper", "acknowledgePurchase failed", e)
            BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                .build()
        }
    }

    /**
     * Consumes a purchase (for consumables like hint packs).
     * Returns a BillingResult indicating success or failure.
     */
    suspend fun consumePurchase(purchaseToken: String): BillingResult {
        if (!isReady()) {
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        val params = ConsumeParams.newBuilder()
            .setPurchaseToken(purchaseToken)
            .build()

        return try {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                client?.consumeAsync(params) { billingResult, _ ->
                    cont.resume(billingResult)
                } ?: cont.resume(
                    BillingResult.newBuilder()
                        .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                        .build()
                )
            }
        } catch (e: Exception) {
            Log.e("BillingClientWrapper", "consumePurchase failed", e)
            BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                .build()
        }
    }

    /**
     * Queries all purchases (owned items) for the user.
     * Returns a Result containing the list of purchased items or an error.
     */
    suspend fun queryPurchases(): Result<List<Purchase>> {
        if (!isReady()) {
            return Result.failure(Exception("BillingClient not ready"))
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        return try {
            val result = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                client?.queryPurchasesAsync(params) { billingResult, purchasesList ->
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(purchasesList ?: emptyList())
                    } else {
                        cont.resumeWithException(
                            Exception("queryPurchases failed: ${billingResult.debugMessage}")
                        )
                    }
                } ?: cont.resumeWithException(Exception("BillingClient is null"))
            }
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Gets the current list of owned purchases from the last update.
     */
    fun getCurrentPurchases(): List<Purchase> = _purchaseUpdates.value
}