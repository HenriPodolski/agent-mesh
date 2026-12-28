package com.webjected.agentmesh.data.billing

import android.app.Activity
import android.content.Context
import androidx.annotation.StringRes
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
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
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
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    val fallbackPrice: String,
    val isPopular: Boolean = false,
)

data class TipProductUi(
    val productId: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    val formattedPrice: String,
    val isPopular: Boolean = false,
    val isAvailableInPlayStore: Boolean = false,
)

data class TipJarState(
    val connectionState: TipJarConnectionState = TipJarConnectionState.IDLE,
    val products: List<TipProductUi> = TipJarBillingManager.DEFAULT_TIERS.map {
        TipProductUi(
            productId = it.productId,
            titleRes = it.titleRes,
            subtitleRes = it.subtitleRes,
            formattedPrice = it.fallbackPrice,
            isPopular = it.isPopular,
            isAvailableInPlayStore = false,
        )
    },
    val purchasingProductId: String? = null,
    val showThankYou: Boolean = false,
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
                        statusMessage = AppText.get(R.string.tip_store_unavailable),
                    )
                }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                // Consume any unconsumed tip so it can be tipped again
                queryUnconsumedPurchases()
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        statusMessage = AppText.get(R.string.tip_finishing_previous),
                    )
                }
            }
            else -> {
                _state.update {
                    it.copy(
                        purchasingProductId = null,
                        statusMessage = AppText.get(R.string.tip_failed),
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
                AppText.get(R.string.tip_store_unavailable)
            } else {
                refreshStoreProducts()
                AppText.get(R.string.tip_not_available_yet)
            }
        }

        _state.update { it.copy(purchasingProductId = productId, statusMessage = null, showThankYou = false) }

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
            return AppText.get(R.string.tip_failed)
        }
        return null
    }

    fun clearThankYouBanner() {
        _state.update { it.copy(showThankYou = false) }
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
                        AppText.get(R.string.tip_not_available_yet)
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
                        statusMessage = AppText.get(R.string.tip_pending),
                    )
                }
            }
            Purchase.PurchaseState.PURCHASED -> {
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                    if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        _state.update {
                            it.copy(
                                purchasingProductId = null,
                                statusMessage = null,
                                showThankYou = true,
                                tipsCompletedCount = it.tipsCompletedCount + 1,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                purchasingProductId = null,
                                statusMessage = AppText.get(R.string.tip_pending),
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
        const val PRICE_UNAVAILABLE_PLACEHOLDER = "—"

        val DEFAULT_TIERS: List<TipTierSpec> = listOf(
            TipTierSpec(
                productId = PRODUCT_TIP_COFFEE,
                titleRes = R.string.tip_coffee_title,
                subtitleRes = R.string.tip_coffee_sub,
                fallbackPrice = PRICE_UNAVAILABLE_PLACEHOLDER,
            ),
            TipTierSpec(
                productId = PRODUCT_TIP_LUNCH,
                titleRes = R.string.tip_lunch_title,
                subtitleRes = R.string.tip_lunch_sub,
                fallbackPrice = PRICE_UNAVAILABLE_PLACEHOLDER,
                isPopular = true,
            ),
            TipTierSpec(
                productId = PRODUCT_TIP_SUPPORTER,
                titleRes = R.string.tip_supporter_title,
                subtitleRes = R.string.tip_supporter_sub,
                fallbackPrice = PRICE_UNAVAILABLE_PLACEHOLDER,
            ),
        )

        fun friendlyBillingError(responseCode: Int): String = when (responseCode) {
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
            -> AppText.get(R.string.tip_store_unavailable)
            BillingClient.BillingResponseCode.NETWORK_ERROR ->
                AppText.get(R.string.tip_offline)
            else ->
                AppText.get(R.string.tip_not_available_yet)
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
                    titleRes = tier.titleRes,
                    subtitleRes = tier.subtitleRes,
                    formattedPrice = price,
                    isPopular = tier.isPopular,
                    isAvailableInPlayStore = details != null,
                )
            }
        }
    }
}
