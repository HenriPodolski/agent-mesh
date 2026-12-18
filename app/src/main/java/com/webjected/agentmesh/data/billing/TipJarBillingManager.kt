package com.webjected.agentmesh.data.billing

import android.app.Activity
import android.content.Context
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TipJarConnectionState {
    IDLE,
    CONNECTING,
    READY,
    PRODUCTS_NOT_CONFIGURED,
    STORE_UNAVAILABLE,
}

data class TipTierSpec(
    val productId: String,
    val title: String,
    val subtitle: String,
    val fallbackPrice: String,
    val badge: String? = null,
)

data class TipProductUi(
    val productId: String,
    val title: String,
    val subtitle: String,
    val formattedPrice: String,
    val badge: String? = null,
    val isAvailableInPlayStore: Boolean = false,
)

data class TipJarState(
    val connectionState: TipJarConnectionState = TipJarConnectionState.IDLE,
    val products: List<TipProductUi> = TipJarBillingManager.DEFAULT_TIERS.map {
        TipProductUi(
            productId = it.productId,
            title = it.title,
            subtitle = it.subtitle,
            formattedPrice = it.fallbackPrice,
            badge = it.badge,
            isAvailableInPlayStore = false,
        )
    },
    val purchasingProductId: String? = null,
    val thankYouMessage: String? = null,
    val statusMessage: String? = null,
    val tipsCompletedCount: Int = 0,
)

/**
 * Manages optional consumable one-time tips ("Tip the Developer") via Google Play Billing 9.2.1.
 *
 * - Uses `enableAutoServiceReconnection()` and `PendingPurchasesParams.enableOneTimeProducts()`.
 * - Uses PBL 9.2.1 `Purchase.productsList` and consumes every completed tip via `consumeAsync`
 *   so users can leave another optional tip anytime.
 */
class TipJarBillingManager(
    context: Context,
) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(TipJarState())
    val state: StateFlow<TipJarState> = _state.asStateFlow()

    private val productDetailsMap = mutableMapOf<String, ProductDetails>()

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases.orEmpty().forEach { handlePurchase(it) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _state.update { it.copy(purchasingProductId = null) }
            }
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> {
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        connectionState = TipJarConnectionState.STORE_UNAVAILABLE,
                        statusMessage = "Google Play Billing is unavailable on this device or account.",
                    )
                }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                // Consume any unconsumed tip so it can be tipped again
                queryUnconsumedPurchases()
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        statusMessage = "Completing a previous tip… please try again in a moment.",
                    )
                }
            }
            else -> {
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        statusMessage = billingResult.debugMessage.ifBlank {
                            "Could not complete Play Store purchase (code ${billingResult.responseCode})."
                        },
                    )
                }
            }
        }
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build(),
        )
        .enableAutoServiceReconnection()
        .build()

    fun refreshStoreProducts() {
        if (_state.value.connectionState == TipJarConnectionState.CONNECTING) return
        _state.update {
            it.copy(
                connectionState = TipJarConnectionState.CONNECTING,
                statusMessage = null,
            )
        }

        if (billingClient.isReady) {
            queryTipProducts()
            queryUnconsumedPurchases()
            return
        }

        billingClient.startConnection(
            object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        queryTipProducts()
                        queryUnconsumedPurchases()
                    } else {
                        _state.update {
                            it.copy(
                                connectionState = TipJarConnectionState.STORE_UNAVAILABLE,
                                statusMessage = friendlyBillingError(billingResult.responseCode),
                            )
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                    // enableAutoServiceReconnection() handles reconnecting automatically on next call
                }
            },
        )
    }

    fun launchTipPurchase(activity: Activity, productId: String): String? {
        val details = productDetailsMap[productId]
        if (details == null) {
            val currentConn = _state.value.connectionState
            return if (currentConn == TipJarConnectionState.STORE_UNAVAILABLE) {
                "Google Play Billing isn't active on this device. Sign in to Google Play to leave an optional tip."
            } else {
                refreshStoreProducts()
                "Tip products aren't live from Google Play yet. Publish the one-time products in Play Console to test live checkout."
            }
        }

        _state.update { it.copy(purchasingProductId = productId, statusMessage = null, thankYouMessage = null) }

        val offerToken = (
            details.oneTimePurchaseOfferDetailsList?.firstOrNull()
                ?: details.oneTimePurchaseOfferDetails
            )?.offerToken
        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
        if (!offerToken.isNullOrBlank()) {
            productParamsBuilder.setOfferToken(offerToken)
        }
        val productParams = productParamsBuilder.build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update { it.copy(purchasingProductId = null) }
            return result.debugMessage.ifBlank { "Unable to launch Google Play checkout (code ${result.responseCode})." }
        }
        return null
    }

    fun clearThankYouBanner() {
        _state.update { it.copy(thankYouMessage = null) }
    }

    private fun queryTipProducts() {
        val productList = DEFAULT_TIERS.map { tier ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(tier.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryResult ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                _state.update {
                    it.copy(
                        connectionState = TipJarConnectionState.STORE_UNAVAILABLE,
                        statusMessage = friendlyBillingError(billingResult.responseCode),
                    )
                }
                return@queryProductDetailsAsync
            }

            val fetched = queryResult.productDetailsList
            productDetailsMap.clear()
            fetched.forEach { pd -> productDetailsMap[pd.productId] = pd }

            val merged = mergeProductCatalog(DEFAULT_TIERS, fetched)
            val anyLive = merged.any { it.isAvailableInPlayStore }

            _state.update {
                it.copy(
                    connectionState = if (anyLive) {
                        TipJarConnectionState.READY
                    } else {
                        TipJarConnectionState.PRODUCTS_NOT_CONFIGURED
                    },
                    products = merged,
                    statusMessage = if (anyLive) {
                        null
                    } else {
                        "Tip products (${DEFAULT_TIERS.joinToString { t -> t.productId }}) will activate once created in Google Play Console."
                    },
                )
            }
        }
    }

    private fun queryUnconsumedPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach { handlePurchase(it) }
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> {
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        statusMessage = "Tip payment is pending confirmation in Google Play. Thank you!",
                    )
                }
            }
            Purchase.PurchaseState.PURCHASED -> {
                val matchedProductId = purchase.productsList.firstOrNull()?.productId
                val tierTitle = DEFAULT_TIERS.firstOrNull { it.productId == matchedProductId }?.title ?: "Tip"
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                    if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        _state.update {
                            it.copy(
                                purchasingProductId = null,
                                statusMessage = null,
                                thankYouMessage = "Thank you for your $tierTitle! Your support keeps Agent Mesh private, local-first, and ad-free.",
                                tipsCompletedCount = it.tipsCompletedCount + 1,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                purchasingProductId = null,
                                statusMessage = "Purchase received — finalizing consumption (code ${consumeResult.responseCode}).",
                            )
                        }
                    }
                }
            }
            else -> {
                _state.update { it.copy(purchasingProductId = null) }
            }
        }
    }

    companion object {
        const val PRODUCT_TIP_COFFEE = "tip_coffee"
        const val PRODUCT_TIP_LUNCH = "tip_lunch"
        const val PRODUCT_TIP_SUPPORTER = "tip_supporter"

        val DEFAULT_TIERS: List<TipTierSpec> = listOf(
            TipTierSpec(
                productId = PRODUCT_TIP_COFFEE,
                title = "Coffee Tip",
                subtitle = "Buy the developer a coffee",
                fallbackPrice = "$2.99",
            ),
            TipTierSpec(
                productId = PRODUCT_TIP_LUNCH,
                title = "Lunch Tip",
                subtitle = "Fuel an evening of MCP & Compose polish",
                fallbackPrice = "$5.99",
                badge = "Popular",
            ),
            TipTierSpec(
                productId = PRODUCT_TIP_SUPPORTER,
                title = "Super Supporter",
                subtitle = "Keep Agent Mesh 100% local-first & ad-free",
                fallbackPrice = "$14.99",
            ),
        )

        fun friendlyBillingError(responseCode: Int): String = when (responseCode) {
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
            -> "Google Play Store isn't active on this device right now. Optional tipping works automatically once signed in to Google Play."
            BillingClient.BillingResponseCode.NETWORK_ERROR ->
                "You're offline. Reconnect to load Google Play tip prices."
            else ->
                "Google Play Billing is temporarily unavailable. Tap Refresh to try again."
        }

        fun mergeProductCatalog(
            tiers: List<TipTierSpec>,
            storeDetails: List<ProductDetails>,
        ): List<TipProductUi> {
            val byId = storeDetails.associateBy { it.productId }
            return tiers.map { tier ->
                val details = byId[tier.productId]
                val offer = details?.oneTimePurchaseOfferDetailsList?.firstOrNull()
                    ?: details?.oneTimePurchaseOfferDetails
                val price = offer?.formattedPrice ?: tier.fallbackPrice
                TipProductUi(
                    productId = tier.productId,
                    title = details?.name?.takeIf { it.isNotBlank() } ?: tier.title,
                    subtitle = details?.description?.takeIf { it.isNotBlank() } ?: tier.subtitle,
                    formattedPrice = price,
                    badge = tier.badge,
                    isAvailableInPlayStore = details != null,
                )
            }
        }
    }
}
