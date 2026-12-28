package com.finnvek.knittools.billing

import com.finnvek.knittools.ChartIntegration
import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResult
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.finnvek.knittools.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BillingManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @ApplicationScope applicationScope: CoroutineScope,
        private val ownershipCache: PurchaseOwnershipCache = PurchaseOwnershipCache.None,
    ) {
        private val scope =
            CoroutineScope(applicationScope.coroutineContext + SupervisorJob(applicationScope.coroutineContext[Job]))

        private val _isProPurchased = MutableStateFlow(false)
        val isProPurchased: StateFlow<Boolean> = _isProPurchased.asStateFlow()

        private val _purchaseStateReady = MutableStateFlow(false)
        val purchaseStateReady: StateFlow<Boolean> = _purchaseStateReady.asStateFlow()

        private val _purchaseQueryFailed = MutableStateFlow(false)
        val purchaseQueryFailed: StateFlow<Boolean> = _purchaseQueryFailed.asStateFlow()

        private val _productDetails = MutableStateFlow<ProductDetails?>(null)
        val productDetails: StateFlow<ProductDetails?> = _productDetails.asStateFlow()

        private val _selectedOffer = MutableStateFlow<SelectedOneTimeOffer?>(null)
        val selectedOffer: StateFlow<SelectedOneTimeOffer?> = _selectedOffer.asStateFlow()

        private val _productStatus = MutableStateFlow<BillingProductStatus>(BillingProductStatus.Loading)
        val productStatus: StateFlow<BillingProductStatus> = _productStatus.asStateFlow()
        private val _productQueryInFlight = MutableStateFlow(false)
        val productQueryInFlight: StateFlow<Boolean> = _productQueryInFlight.asStateFlow()

        private val _purchaseMessages = MutableSharedFlow<BillingUserMessage>(extraBufferCapacity = 1)
        val purchaseMessages: SharedFlow<BillingUserMessage> = _purchaseMessages.asSharedFlow()

        private val _purchaseFlowInFlight = MutableStateFlow(false)
        val purchaseFlowInFlight: StateFlow<Boolean> = _purchaseFlowInFlight.asStateFlow()

        private val _purchasePending = MutableStateFlow(false)
        val purchasePending: StateFlow<Boolean> = _purchasePending.asStateFlow()

        private var billingClient: BillingClient? = null
        private var purchaseUpdatesListener: PurchasesUpdatedListener? = null
        private var disconnectGeneration = 0L
        private var purchaseFlowGeneration = 0L
        private var purchaseHostPaused = false
        private var purchaseHostReturned = false
        private var refreshOwnershipAfterQuery = false
        private var purchaseFlowDisconnected = false
        private var checkoutRetryJob: Job? = null
        private var checkoutRetryCount = 0
        private var purchaseQueryGeneration = 0L
        private var confirmedPurchaseGeneration = 0L
        private var inFlightPurchaseQueryGeneration: Long? = null
        private var productQueryGeneration = 0L
        private var productQueryJob: Job? = null
        private var refreshProductAfterQuery = false
        private var offerExpiryJob: Job? = null
        private var alreadyOwnedRecoveryJob: Job? = null
        private var priceNeedsReview = false
        private var lastPublishedOffer: SelectedOneTimeOffer? = null
        private val acknowledgementsInFlight = mutableSetOf<String>()
        private val finishedAcknowledgementTokens = mutableSetOf<String>()
        private val pendingAcknowledgementRetries = mutableSetOf<String>()
        private val acknowledgementRetryCounts = mutableMapOf<String, Int>()
        private var connectionAttempt = 0
        private var connectionRetryJob: Job? = null
        private val initialConnectionReady = MutableStateFlow(false)

        private val shouldIgnorePurchaseRequest: Boolean
            get() = _isProPurchased.value || _purchaseFlowInFlight.value || alreadyOwnedRecoveryJob?.isActive == true

        private val checkoutRetriesExhausted: Boolean
            get() = returnedDisconnectedPurchaseFlow != null && checkoutRetryCount >= CHECKOUT_MAX_RETRIES

        private val returnedDisconnectedPurchaseFlow: Long?
            get() =
                returnedPurchaseFlow.takeIf { purchaseFlowDisconnected }

        private val returnedPurchaseFlow: Long?
            get() = purchaseFlowGeneration.takeIf { purchaseHostReturned && !purchaseHostPaused }

        fun initialize() {
            if (ChartIntegration.enabled) {
                _purchaseStateReady.value = true
                return
            }
            if (billingClient != null) destroy()
            _purchaseStateReady.value = false
            _purchaseQueryFailed.value = false
            finishPurchaseFlow()
            resetProductDetails()
            connectionAttempt = 0
            connectionRetryJob?.cancel()
            connectionRetryJob = null
            lateinit var listener: PurchasesUpdatedListener
            listener =
                PurchasesUpdatedListener { result, purchases ->
                    scope.launch {
                        if (purchaseUpdatesListener === listener) {
                            onPurchasesUpdated(result, purchases)
                        }
                    }
                }
            purchaseUpdatesListener = listener
            val client =
                BillingClient
                    .newBuilder(context)
                    .setListener(listener)
                    .enablePendingPurchases(
                        PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
                    ).enableAutoServiceReconnection()
                    .build()
            billingClient = client
            scope.launch {
                val cachedOwned = ownershipCache.read()
                if (cachedOwned && billingClient === client && !_purchaseStateReady.value) {
                    _isProPurchased.value = true
                }
            }

            startBillingConnection()
        }

        private fun startBillingConnection() {
            val client = billingClient ?: return
            connectionAttempt++
            client.startConnection(ConnectionListener(client))
        }

        private inner class ConnectionListener(
            private val client: BillingClient,
        ) : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (billingClient !== client) return
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    if (scheduleConnectionRetry()) return
                    connectionAttempt = 0
                    _purchaseQueryFailed.value = !_purchaseStateReady.value
                    resetProductDetails(unavailable = result.toUserMessage())
                    return
                }
                connectionAttempt = 0
                connectionRetryJob?.cancel()
                connectionRetryJob = null
                scope.launch {
                    if (inFlightPurchaseQueryGeneration == null) {
                        queryPurchases()
                    }
                    retryProductDetails()
                }
                initialConnectionReady.value = true
            }

            override fun onBillingServiceDisconnected() {
                if (billingClient !== client) return
                disconnectGeneration++
                purchaseFlowDisconnected = _purchaseFlowInFlight.value
                // Automatic reconnection does not rerun onBillingSetupFinished.
                // Keep the offer until the next query refreshes or invalidates it.
                if (productQueryJob?.isActive == true) {
                    refreshProductAfterQuery = true
                } else {
                    retryProductDetails()
                }
                if (returnedDisconnectedPurchaseFlow != null) refreshPurchaseOwnership()
            }
        }

        private fun scheduleConnectionRetry(): Boolean {
            if (connectionAttempt >= CONNECTION_MAX_ATTEMPTS) return false
            connectionRetryJob?.cancel()
            connectionRetryJob =
                scope.launch {
                    delay(CONNECTION_RETRY_DELAY_MS)
                    connectionRetryJob = null
                    startBillingConnection()
                }
            return true
        }

        fun launchPurchaseFlow(
            activity: Activity,
            displayedOffer: SelectedOneTimeOffer?,
        ) {
            if (shouldIgnorePurchaseRequest) {
                if (checkoutRetriesExhausted) {
                    _purchaseMessages.tryEmit(BillingUserMessage.PURCHASE_UNAVAILABLE)
                    refreshPurchaseOwnership()
                }
                return
            }
            if (_purchasePending.value) {
                _purchaseMessages.tryEmit(BillingUserMessage.PURCHASE_PENDING)
                return
            }
            if (productQueryJob?.isActive == true) {
                _purchaseMessages.tryEmit(BillingUserMessage.PRICE_REFRESHING)
                return
            }
            val launch = _selectedOffer.value?.launchDetails
            val now = System.currentTimeMillis()
            if (launch.isOutsideWindow(now)) {
                resetProductDetails()
                lastPublishedOffer = null
                priceNeedsReview = true
                retryProductDetails()
            }
            val offer = _selectedOffer.value
            if (priceNeedsReview || (offer != null && offer != displayedOffer)) {
                priceNeedsReview = false
                _purchaseMessages.tryEmit(BillingUserMessage.PRICE_CHANGED_REVIEW)
                return
            }
            val details = _productDetails.value
            if (details == null || offer == null) {
                _purchaseMessages.tryEmit(_productStatus.value.unavailableMessage)
                return
            }

            val flowParams = billingFlowParams(details, offer.offerToken)
            purchaseFlowGeneration++
            _purchaseFlowInFlight.value = true
            val result =
                billingClient?.launchBillingFlow(activity, flowParams)
                    ?: run {
                        finishPurchaseFlow()
                        _purchaseMessages.tryEmit(BillingUserMessage.PURCHASE_FAILED)
                        return
                    }
            applyPurchaseFlowResult(result)
        }

        fun onPurchaseHostPaused() {
            purchaseHostPaused = true
        }

        fun refreshPurchasesOnResume() {
            if (purchaseHostPaused) {
                purchaseHostPaused = false
                purchaseHostReturned = _purchaseFlowInFlight.value
                if (!purchaseHostReturned && inFlightPurchaseQueryGeneration != null) {
                    refreshOwnershipAfterQuery = true
                    return
                }
            }
            refreshPurchaseOwnership()
        }

        private fun refreshPurchaseOwnership() {
            if (ChartIntegration.enabled) return
            if (!_purchaseStateReady.value &&
                !_purchaseQueryFailed.value &&
                returnedDisconnectedPurchaseFlow == null
            ) {
                return
            }
            scope.launch {
                if (awaitInitialBillingConnection() && inFlightPurchaseQueryGeneration != purchaseQueryGeneration) {
                    queryPurchases()
                }
            }
        }

        /**
         * Hintanäkymä tuli näkyviin. Muutos, joka tapahtui näkymän ollessa poissa, ei vaadi
         * vahvistusta, koska käyttäjä näkee nyt ajantasaisen hinnan. Haun aikana muuttuva hinta
         * asettaa vahvistusvaatimuksen uudelleen.
         */
        fun onPriceViewResumed() {
            priceNeedsReview = false
            retryProductDetails()
        }

        fun retryProductDetails() {
            if (productQueryJob?.isActive == true) return
            val client =
                billingClient ?: run {
                    resetProductDetails(unavailable = BillingUserMessage.PURCHASE_UNAVAILABLE)
                    return
                }
            val generation = ++productQueryGeneration
            if (_purchasePending.value) {
                scope.launch {
                    if (inFlightPurchaseQueryGeneration == null) queryPurchases()
                }
            }
            if (_selectedOffer.value == null) _productStatus.value = BillingProductStatus.Loading
            val query =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val result = client.queryProProductDetails()
                        when {
                            billingClient !== client || generation != productQueryGeneration -> Unit
                            result == null -> clearProductQuote(unavailable = BillingUserMessage.PURCHASE_FAILED)
                            else -> applyProductDetailsResult(result)
                        }
                    } finally {
                        val isCurrentQuery = generation == productQueryGeneration
                        when {
                            isCurrentQuery && refreshProductAfterQuery -> {
                                productQueryJob = null
                                refreshProductAfterQuery = false
                                retryProductDetails()
                            }

                            isCurrentQuery -> {
                                productQueryJob = null
                                _productQueryInFlight.value = false
                            }
                        }
                    }
                }
            productQueryJob = query
            _productQueryInFlight.value = true
            if (!query.start()) _productQueryInFlight.value = false
        }

        suspend fun restorePurchasesWithResult(): RestorePurchasesResult {
            if (!awaitInitialBillingConnection()) return RestorePurchasesResult.FAILED

            return when (val result = queryPurchasesInternal()) {
                is PurchaseQueryResult.Success -> {
                    if (result.isOwned) {
                        RestorePurchasesResult.RESTORED
                    } else {
                        RestorePurchasesResult.NOT_FOUND
                    }
                }

                PurchaseQueryResult.Failure -> {
                    RestorePurchasesResult.FAILED
                }
            }
        }

        internal fun onPurchasesUpdated(
            result: BillingResult,
            purchases: List<Purchase>?,
        ) {
            finishPurchaseFlow()
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    purchases?.forEach { purchase ->
                        if (purchase.products.contains(PRODUCT_ID)) {
                            when (purchase.purchaseState) {
                                Purchase.PurchaseState.PURCHASED -> {
                                    _purchasePending.value = false
                                    purchaseQueryGeneration++
                                    confirmedPurchaseGeneration = purchaseQueryGeneration
                                    _isProPurchased.value = true
                                    _purchaseStateReady.value = true
                                    _purchaseQueryFailed.value = false
                                    scope.launch { ownershipCache.write(true) }
                                    acknowledgePurchase(purchase)
                                }

                                Purchase.PurchaseState.PENDING -> {
                                    val interruptedInitialQuery =
                                        !_purchaseStateReady.value &&
                                            inFlightPurchaseQueryGeneration == purchaseQueryGeneration
                                    purchaseQueryGeneration++
                                    _purchasePending.value = true
                                    _purchaseMessages.tryEmit(BillingUserMessage.PURCHASE_PENDING)
                                    if (interruptedInitialQuery) scope.launch { queryPurchases() }
                                }

                                else -> {
                                    // Unspecified purchases do not change entitlement.
                                }
                            }
                        }
                    }
                }

                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    restoreAlreadyOwnedPurchase()
                }

                else -> {
                    _purchaseMessages.tryEmit(result.toUserMessage())
                }
            }
        }

        fun destroy() {
            refreshOwnershipAfterQuery = false
            purchaseHostPaused = false
            inFlightPurchaseQueryGeneration = null
            purchaseUpdatesListener = null
            purchaseQueryGeneration++
            _purchasePending.value = false
            resetProductDetails()
            priceNeedsReview = false
            lastPublishedOffer = null
            scope.coroutineContext.cancelChildren()
            alreadyOwnedRecoveryJob = null
            connectionRetryJob?.cancel()
            connectionRetryJob = null
            val client = billingClient
            billingClient = null
            client?.endConnection()
            acknowledgementsInFlight.clear()
            finishedAcknowledgementTokens.clear()
            pendingAcknowledgementRetries.clear()
            acknowledgementRetryCounts.clear()
            _purchaseStateReady.value = false
            _purchaseQueryFailed.value = false
            initialConnectionReady.value = false
            finishPurchaseFlow()
        }

        private fun finishPurchaseFlow() {
            checkoutRetryJob?.cancel()
            checkoutRetryJob = null
            checkoutRetryCount = 0
            purchaseHostReturned = false
            purchaseFlowDisconnected = false
            _purchaseFlowInFlight.value = false
        }

        internal suspend fun queryPurchases(): Boolean = queryPurchasesInternal() is PurchaseQueryResult.Success

        private suspend fun awaitInitialBillingConnection(): Boolean {
            val client = billingClient ?: return false
            if (client.isReady || initialConnectionReady.value || _purchaseStateReady.value) return true
            if (_purchaseQueryFailed.value && connectionAttempt == 0) {
                startBillingConnection()
            }
            val connected =
                withTimeoutOrNull(RESTORE_CONNECTION_WAIT_TIMEOUT_MS) {
                    initialConnectionReady.first { it }
                    true
                } ?: false
            return connected && billingClient === client
        }

        private fun restoreAlreadyOwnedPurchase() {
            if (alreadyOwnedRecoveryJob?.isActive == true) return
            alreadyOwnedRecoveryJob =
                scope.launch(start = CoroutineStart.LAZY) {
                    val result = queryPurchasesInternal()
                    if (result !is PurchaseQueryResult.Success || !result.isOwned) {
                        _purchaseMessages.tryEmit(BillingUserMessage.ALREADY_OWNED_RESTORE_FAILED)
                    }
                }
            alreadyOwnedRecoveryJob?.start()
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun queryPurchasesInternal(): PurchaseQueryResult {
            try {
                val client = billingClient ?: return PurchaseQueryResult.Failure
                val queriedDisconnect = disconnectGeneration
                val checkoutToReconcile = returnedPurchaseFlow
                val generation = ++purchaseQueryGeneration
                inFlightPurchaseQueryGeneration = generation
                val params =
                    QueryPurchasesParams
                        .newBuilder()
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()

                val result =
                    try {
                        client.queryPurchasesAsync(params)
                    } catch (e: CancellationException) {
                        if (billingClient === client && generation == purchaseQueryGeneration) onPurchaseQueryFailed()
                        throw e
                    } catch (_: Exception) {
                        null
                    } finally {
                        if (inFlightPurchaseQueryGeneration == generation) inFlightPurchaseQueryGeneration = null
                    }
                if (billingClient !== client) return PurchaseQueryResult.Failure
                if (generation != purchaseQueryGeneration) {
                    return if (confirmedPurchaseGeneration > generation) {
                        PurchaseQueryResult.Success(_isProPurchased.value)
                    } else {
                        PurchaseQueryResult.Failure
                    }
                }
                if (result?.billingResult?.responseCode != BillingClient.BillingResponseCode.OK) {
                    onPurchaseQueryFailed()
                    return PurchaseQueryResult.Failure
                }

                val proPurchases =
                    result.purchasesList.filter { it.isProPurchaseInState(Purchase.PurchaseState.PURCHASED) }
                val owned = proPurchases.isNotEmpty()
                confirmedPurchaseGeneration = generation
                _isProPurchased.value = owned
                scope.launch { ownershipCache.write(owned) }
                _purchasePending.value =
                    result.purchasesList.any { it.isProPurchaseInState(Purchase.PurchaseState.PENDING) }
                _purchaseStateReady.value = true
                _purchaseQueryFailed.value = false
                proPurchases.filter { !it.isAcknowledged }.forEach { acknowledgePurchase(it) }
                reconcileReturnedCheckout(checkoutToReconcile, queriedDisconnect, owned || _purchasePending.value)
                return PurchaseQueryResult.Success(owned)
            } finally {
                if (refreshOwnershipAfterQuery && inFlightPurchaseQueryGeneration == null) {
                    refreshOwnershipAfterQuery = false
                    refreshPurchaseOwnership()
                }
            }
        }

        private fun reconcileReturnedCheckout(
            queriedCheckout: Long?,
            queriedDisconnect: Long,
            hasPurchase: Boolean,
        ) {
            val returnedCheckout = returnedPurchaseFlow ?: return
            if (queriedCheckout != returnedCheckout || (!hasPurchase && queriedDisconnect != disconnectGeneration)) {
                refreshPurchaseOwnership()
            } else if (hasPurchase || purchaseFlowDisconnected) {
                finishPurchaseFlow()
            }
        }

        private fun onPurchaseQueryFailed() {
            _purchaseQueryFailed.value = !_purchaseStateReady.value
            val checkout = returnedDisconnectedPurchaseFlow ?: return
            if (checkoutRetryJob?.isActive == true) return
            if (checkoutRetryCount >= CHECKOUT_MAX_RETRIES) {
                _purchaseMessages.tryEmit(BillingUserMessage.PURCHASE_UNAVAILABLE)
                return
            }
            checkoutRetryCount++
            checkoutRetryJob =
                scope.launch {
                    delay(CONNECTION_RETRY_DELAY_MS * checkoutRetryCount)
                    checkoutRetryJob = null
                    if (checkout == returnedDisconnectedPurchaseFlow && inFlightPurchaseQueryGeneration == null) {
                        queryPurchases()
                    }
                }
        }

        internal fun applyProductDetailsResult(result: ProductDetailsResult) {
            if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                clearProductQuote(unavailable = result.billingResult.toUserMessage())
                return
            }

            val details =
                result.productDetailsList?.firstOrNull {
                    it.productId == PRODUCT_ID && it.productType == BillingClient.ProductType.INAPP
                }
            val selectedOffer = details?.let { selectOneTimePurchaseOffer(it) }
            if (details == null || selectedOffer == null) {
                clearProductQuote(unavailable = BillingUserMessage.PURCHASE_UNAVAILABLE)
                return
            }
            if (lastPublishedOffer?.requiresReviewAgainst(selectedOffer) == true) {
                priceNeedsReview = true
            }
            _productDetails.value = details
            lastPublishedOffer = selectedOffer
            _selectedOffer.value = selectedOffer
            _productStatus.value = BillingProductStatus.Available
            offerExpiryJob?.cancel()
            offerExpiryJob =
                selectedOffer.launchDetails?.let { launch ->
                    scope.launch {
                        delay((launch.endsAtMillis - System.currentTimeMillis()).coerceAtLeast(0L))
                        // Detach this job before reset cancels the superseded quote's jobs.
                        offerExpiryJob = null
                        resetProductDetails()
                        priceNeedsReview = true
                        retryProductDetails()
                    }
                }
        }

        @Suppress("TooGenericExceptionCaught")
        private fun acknowledgePurchase(purchase: Purchase) {
            val purchaseToken = purchase.purchaseToken
            val isEligibleForAcknowledgement =
                !purchase.isAcknowledged &&
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                    purchase.products.contains(PRODUCT_ID)
            if (!isEligibleForAcknowledgement) return
            if (purchaseToken.isBlank() ||
                purchaseToken in finishedAcknowledgementTokens ||
                purchaseToken in pendingAcknowledgementRetries ||
                !acknowledgementsInFlight.add(purchaseToken)
            ) {
                return
            }
            try {
                val params =
                    AcknowledgePurchaseParams
                        .newBuilder()
                        .setPurchaseToken(purchaseToken)
                        .build()
                val client = billingClient
                if (client == null) {
                    acknowledgementsInFlight.remove(purchaseToken)
                    return
                }
                client.acknowledgePurchase(params) { result ->
                    scope.launch {
                        if (billingClient !== client) return@launch
                        acknowledgementsInFlight.remove(purchaseToken)
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            finishedAcknowledgementTokens.add(purchaseToken)
                            pendingAcknowledgementRetries.remove(purchaseToken)
                            acknowledgementRetryCounts.remove(purchaseToken)
                        } else if (shouldRetryAcknowledgement(result.responseCode)) {
                            scheduleAcknowledgementRetry(purchaseToken)
                        } else {
                            pendingAcknowledgementRetries.remove(purchaseToken)
                            acknowledgementRetryCounts.remove(purchaseToken)
                        }
                    }
                }
            } catch (e: CancellationException) {
                acknowledgementsInFlight.remove(purchaseToken)
                throw e
            } catch (_: Exception) {
                acknowledgementsInFlight.remove(purchaseToken)
                scheduleAcknowledgementRetry(purchaseToken)
            }
        }

        private fun scheduleAcknowledgementRetry(purchaseToken: String) {
            if (!pendingAcknowledgementRetries.add(purchaseToken)) return
            val retryCount = (acknowledgementRetryCounts[purchaseToken] ?: 0) + 1
            if (retryCount > ACKNOWLEDGEMENT_MAX_RETRIES) {
                pendingAcknowledgementRetries.remove(purchaseToken)
                return
            }
            acknowledgementRetryCounts[purchaseToken] = retryCount
            scope.launch {
                do {
                    delay(ACKNOWLEDGEMENT_RETRY_DELAY_MS)
                } while (inFlightPurchaseQueryGeneration == purchaseQueryGeneration)
                pendingAcknowledgementRetries.remove(purchaseToken)
                if (!queryPurchases() &&
                    purchaseToken !in finishedAcknowledgementTokens &&
                    purchaseToken !in acknowledgementsInFlight
                ) {
                    scheduleAcknowledgementRetry(purchaseToken)
                }
            }
        }

        internal fun applyPurchaseFlowResult(result: BillingResult) {
            if (result.responseCode == BillingClient.BillingResponseCode.OK) return
            finishPurchaseFlow()
            if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                restoreAlreadyOwnedPurchase()
            } else {
                _purchaseMessages.tryEmit(result.toUserMessage())
            }
        }

        private fun resetProductDetails(unavailable: BillingUserMessage? = null) {
            productQueryGeneration++
            productQueryJob?.cancel()
            productQueryJob = null
            refreshProductAfterQuery = false
            _productQueryInFlight.value = false
            clearProductQuote(unavailable)
        }

        private fun clearProductQuote(unavailable: BillingUserMessage?) {
            offerExpiryJob?.cancel()
            offerExpiryJob = null
            _productDetails.value = null
            _selectedOffer.value = null
            _productStatus.value = BillingProductStatus.Loading
            if (unavailable != null) _productStatus.value = BillingProductStatus.Unavailable(unavailable)
        }

        companion object {
            const val PRODUCT_ID = "knittools_pro"
            private const val CONNECTION_MAX_ATTEMPTS = 3
            private const val CONNECTION_RETRY_DELAY_MS = 2_000L
            private const val CHECKOUT_MAX_RETRIES = 3
            private const val ACKNOWLEDGEMENT_MAX_RETRIES = 3
            private const val ACKNOWLEDGEMENT_RETRY_DELAY_MS = 5_000L
            private const val RESTORE_CONNECTION_WAIT_TIMEOUT_MS = 2_000L
        }
    }

@Suppress("TooGenericExceptionCaught")
private suspend fun BillingClient.queryProProductDetails(): ProductDetailsResult? {
    val product =
        QueryProductDetailsParams.Product
            .newBuilder()
            .setProductId(BillingManager.PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
    val params =
        QueryProductDetailsParams
            .newBuilder()
            .setProductList(listOf(product))
            .build()
    return try {
        queryProductDetails(params)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

private fun billingFlowParams(
    details: ProductDetails,
    offerToken: String,
): BillingFlowParams {
    val productParams =
        BillingFlowParams.ProductDetailsParams
            .newBuilder()
            .setProductDetails(details)
            .apply {
                if (offerToken.isNotBlank()) setOfferToken(offerToken)
            }.build()
    return BillingFlowParams
        .newBuilder()
        .setProductDetailsParamsList(listOf(productParams))
        .build()
}

private fun Purchase.isProPurchaseInState(state: Int): Boolean =
    BillingManager.PRODUCT_ID in products && purchaseState == state

private fun shouldRetryAcknowledgement(responseCode: Int): Boolean =
    responseCode == BillingClient.BillingResponseCode.NETWORK_ERROR ||
        responseCode == BillingClient.BillingResponseCode.SERVICE_DISCONNECTED ||
        responseCode == BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE ||
        responseCode == BillingClient.BillingResponseCode.ERROR ||
        responseCode == BillingClient.BillingResponseCode.ITEM_NOT_OWNED

private fun BillingResult.toUserMessage(): BillingUserMessage =
    when (responseCode) {
        BillingClient.BillingResponseCode.USER_CANCELED -> {
            BillingUserMessage.PURCHASE_CANCELLED
        }

        BillingClient.BillingResponseCode.NETWORK_ERROR,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
        -> {
            BillingUserMessage.PURCHASE_NETWORK_ERROR
        }

        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE,
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED,
        -> {
            BillingUserMessage.PURCHASE_UNAVAILABLE
        }

        else -> {
            BillingUserMessage.PURCHASE_FAILED
        }
    }

private val BillingProductStatus.unavailableMessage: BillingUserMessage
    get() = (this as? BillingProductStatus.Unavailable)?.message ?: BillingUserMessage.PURCHASE_UNAVAILABLE

enum class RestorePurchasesResult {
    RESTORED,
    NOT_FOUND,
    FAILED,
}

enum class BillingUserMessage {
    PRICE_REFRESHING,
    PRICE_CHANGED_REVIEW,
    PURCHASE_CANCELLED,
    PURCHASE_PENDING,
    PURCHASE_UNAVAILABLE,
    PURCHASE_NETWORK_ERROR,
    PURCHASE_FAILED,
    ALREADY_OWNED_RESTORE_FAILED,
}

data class SelectedOneTimeOffer(
    val formattedPrice: String,
    val offerToken: String,
    val priceAmountMicros: Long = 0L,
    val priceCurrencyCode: String = "",
    val purchaseOptionId: String? = null,
    val offerId: String? = null,
    val launchDetails: LaunchOfferDetails? = null,
)

data class LaunchOfferDetails(
    val startsAtMillis: Long,
    val endsAtMillis: Long,
    val fullPriceMicros: Long?,
)

private fun LaunchOfferDetails?.isOutsideWindow(nowMillis: Long): Boolean =
    this != null && (nowMillis < startsAtMillis || nowMillis >= endsAtMillis)

private fun SelectedOneTimeOffer.requiresReviewAgainst(next: SelectedOneTimeOffer): Boolean =
    formattedPrice != next.formattedPrice ||
        priceCurrencyCode != next.priceCurrencyCode ||
        priceAmountMicros != next.priceAmountMicros ||
        launchDetails.isOutsideWindow(System.currentTimeMillis())

internal fun selectOneTimePurchaseOffer(
    productDetails: ProductDetails,
    nowMillis: Long = System.currentTimeMillis(),
): SelectedOneTimeOffer? {
    val currentOffers = productDetails.oneTimePurchaseOfferDetailsList.orEmpty()
    val permanentOffers =
        (if (currentOffers.isEmpty()) listOfNotNull(productDetails.oneTimePurchaseOfferDetails) else currentOffers)
            .filter { it.rentalDetails == null && it.preorderDetails == null }
    val ordering =
        compareByDescending<ProductDetails.OneTimePurchaseOfferDetails> { it.offerId == null }
            .thenByDescending { it.limitedQuantityInfo == null }
            .thenBy { it.purchaseOptionId.orEmpty() }
            .thenBy { it.offerId.orEmpty() }
            .thenBy { it.priceAmountMicros }
            .thenBy { it.offerToken.orEmpty() }
    val launch = permanentOffers.filter { it.launchDetails(nowMillis) != null }.minWithOrNull(ordering)
    val selected =
        launch ?: permanentOffers
            .filter { it.offerId == null && it.validTimeWindow == null }
            .minWithOrNull(ordering)
    return selected?.let {
        SelectedOneTimeOffer(
            formattedPrice = it.formattedPrice,
            offerToken = it.offerToken.orEmpty(),
            priceAmountMicros = it.priceAmountMicros,
            priceCurrencyCode = it.priceCurrencyCode,
            purchaseOptionId = it.purchaseOptionId,
            offerId = it.offerId,
            launchDetails = it.launchDetails(nowMillis),
        )
    }
}

private fun ProductDetails.OneTimePurchaseOfferDetails.launchDetails(nowMillis: Long): LaunchOfferDetails? {
    if (offerId != "launch" || offerToken.isNullOrBlank()) return null
    val start = validTimeWindow?.startTimeMillis ?: return null
    val end = validTimeWindow?.endTimeMillis ?: return null
    if (start <= 0L || end == Long.MAX_VALUE || start >= end) return null
    if (nowMillis < start || nowMillis >= end) return null
    return LaunchOfferDetails(start, end, fullPriceMicros?.takeIf { it > priceAmountMicros })
}

sealed interface BillingProductStatus {
    data object Loading : BillingProductStatus

    data object Available : BillingProductStatus

    data class Unavailable(
        val message: BillingUserMessage,
    ) : BillingProductStatus
}

private sealed interface PurchaseQueryResult {
    data class Success(
        val isOwned: Boolean,
    ) : PurchaseQueryResult

    data object Failure : PurchaseQueryResult
}
