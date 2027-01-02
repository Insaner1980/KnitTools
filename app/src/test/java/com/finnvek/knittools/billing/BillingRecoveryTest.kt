package com.finnvek.knittools.billing

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import androidx.lifecycle.ViewModelStore
import com.android.billingclient.api.AcknowledgePurchaseResponseListener
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResult
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesResult
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.TrialManager
import com.finnvek.knittools.pro.TrialStartResult
import com.finnvek.knittools.pro.TrialState
import com.finnvek.knittools.ui.screens.pro.ProUpgradeViewModel
import com.finnvek.knittools.ui.screens.pro.TrialJourneyCoordinator
import com.finnvek.knittools.ui.screens.settings.SettingsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
abstract class BillingRecoveryFixture {
    protected val dispatcher = UnconfinedTestDispatcher()
    protected val client = mockk<BillingClient>(relaxed = true)
    protected val builder = mockk<BillingClient.Builder>(relaxed = true)
    protected val ownershipCache = mockk<PurchaseOwnershipCache>(relaxed = true)
    protected val recoveryScheduler = mockk<PurchaseRecoveryScheduler>(relaxed = true)
    protected lateinit var connection: BillingClientStateListener
    protected lateinit var purchaseUpdates: PurchasesUpdatedListener
    protected lateinit var billing: BillingManager
    protected lateinit var trial: TrialManager
    protected val trialStates = MutableStateFlow(TrialState(hasStarted = true))
    protected lateinit var pro: ProManager
    protected lateinit var viewModel: ProUpgradeViewModel
    protected val viewModels = ViewModelStore()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(BillingClient::class)
        mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
        every { BillingClient.newBuilder(any()) } returns builder
        every { builder.setListener(any()) } answers {
            purchaseUpdates = firstArg()
            builder
        }
        every { builder.enablePendingPurchases(any()) } returns builder
        every { builder.enableAutoServiceReconnection() } returns builder
        every { builder.build() } returns client
        every { client.startConnection(any()) } answers {
            connection = firstArg()
        }
        every { client.isReady } returns true
        coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.ERROR)
        coEvery { client.queryProductDetails(any()) } returns
            ProductDetailsResult(result(BillingClient.BillingResponseCode.OK), emptyList())
        billing = newBillingManager()
        trial = mockk<TrialManager>(relaxed = true)
        every { trial.trialState } returns trialStates
        pro = ProManager(trial, billing, mockk { every { active } returns kotlinx.coroutines.flow.flowOf(false) })
        billing.initialize()
        pro.initialize()
        viewModel = ProUpgradeViewModel(pro, billing, TrialJourneyCoordinator())
        viewModels.put("pro", viewModel)
    }

    @After
    fun tearDown() {
        try {
            if (::billing.isInitialized) billing.destroy()
        } finally {
            try {
                viewModels.clear()
            } finally {
                try {
                    unmockkAll()
                } finally {
                    Dispatchers.resetMain()
                }
            }
        }
    }

    protected fun newBillingManager(cache: PurchaseOwnershipCache = ownershipCache): BillingManager =
        BillingManager(
            mockk<Context>(relaxed = true),
            CoroutineScope(Dispatchers.Main.immediate),
            cache,
            recoveryScheduler,
        )

    protected fun purchased(): Purchase =
        mockk {
            every { products } returns listOf(BillingManager.PRODUCT_ID)
            every { purchaseState } returns Purchase.PurchaseState.PURCHASED
            every { isAcknowledged } returns true
            every { purchaseToken } returns "test-purchase-token"
        }

    protected fun result(code: Int): BillingResult = BillingResult.newBuilder().setResponseCode(code).build()

    protected fun purchases(
        code: Int,
        owned: List<Purchase> = emptyList(),
    ): PurchasesResult = PurchasesResult(result(code), owned)
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingProductQueryRecoveryTest : BillingRecoveryFixture() {
    @Test
    fun `disconnect during a price query retries after the failed query finishes`() =
        runTest(dispatcher) {
            val first = CompletableDeferred<ProductDetailsResult>()
            val unavailable =
                ProductDetailsResult(result(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED), emptyList())
            val notSold = ProductDetailsResult(result(BillingClient.BillingResponseCode.OK), emptyList())
            val replies = listOf(first, CompletableDeferred(notSold)).iterator()
            coEvery { client.queryProductDetails(any()) } coAnswers { replies.next().await() }

            billing.retryProductDetails()
            connection.onBillingServiceDisconnected()
            coVerify(exactly = 1) { client.queryProductDetails(any()) }

            first.complete(unavailable)
            runCurrent()

            coVerify(exactly = 2) { client.queryProductDetails(any()) }
            assertEquals(
                BillingProductStatus.Unavailable(BillingUserMessage.PURCHASE_UNAVAILABLE),
                billing.productStatus.value,
            )
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingRecoveryTest : BillingRecoveryFixture() {
    @Test
    fun `a paid callback during the confirmation delay supersedes missing ownership`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok)
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()
            assertFalse(restore.isCompleted)
            purchaseUpdates.onPurchasesUpdated(result(ok), listOf(purchased()))
            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            coVerify(exactly = 1) { client.queryPurchasesAsync(any()) }
            coVerify(exactly = 0) { ownershipCache.write(false) }
        }

    @Test
    fun `a stalled Play call releases restore and preserves the purchase`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            purchaseUpdates.onPurchasesUpdated(result(ok), listOf(purchased()))
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { CompletableDeferred<PurchasesResult>().await() }
            viewModel.restorePurchases()
            assertTrue(viewModel.isRestoring.value)
            advanceUntilIdle()
            assertFalse(viewModel.isRestoring.value)
            assertTrue(pro.isPro())
            assertEquals(com.finnvek.knittools.R.string.billing_restore_failed, viewModel.statusMessageRes.value)
        }

    @Test
    fun `external gift without order or price appears on the second settings query after trial expiry`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok)
            connection.onBillingSetupFinished(result(ok))
            assertEquals(ProStatus.TRIAL_EXPIRED, pro.proState.value.status)
            val gift =
                Purchase(
                    """{"productId":"knittools_pro","purchaseState":0,"purchaseToken":"gift","acknowledged":true}""",
                    "synthetic",
                )
            val settings = settingsScreen()
            coEvery { client.queryPurchasesAsync(any()) } returnsMany
                listOf(purchases(ok), purchases(ok, listOf(gift)))
            settings.restorePurchases()
            advanceUntilIdle()
            assertEquals(com.finnvek.knittools.R.string.pro_restored, settings.messages.first())
            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            coVerify { ownershipCache.write(true) }
        }

    @Test
    fun `a paid purchase survives a missing result and a failed confirmation until a refund is confirmed`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            purchaseUpdates.onPurchasesUpdated(result(ok), listOf(purchased()))
            coEvery { client.queryPurchasesAsync(any()) } returnsMany
                listOf(purchases(ok), purchases(BillingClient.BillingResponseCode.NETWORK_ERROR))
            assertEquals(RestorePurchasesResult.FAILED, billing.restorePurchasesWithResult())
            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            coVerify(exactly = 0) { ownershipCache.write(false) }

            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok)
            billing.refreshPurchasesOnResume()
            runCurrent()
            assertTrue(pro.isPro())
            advanceUntilIdle()
            assertEquals(ProStatus.TRIAL_EXPIRED, pro.proState.value.status)
            coVerify(exactly = 1) { ownershipCache.write(false) }
        }

    @Test
    fun `pending restoration explains the wait on both screens and a completed payment unlocks`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            val pending = purchased()
            every { pending.purchaseState } returns Purchase.PurchaseState.PENDING
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok, listOf(pending))
            val settings = settingsScreen()
            settings.restorePurchases()
            viewModel.restorePurchases()
            assertEquals(com.finnvek.knittools.R.string.billing_purchase_pending, settings.messages.first())
            assertEquals(com.finnvek.knittools.R.string.billing_purchase_pending, viewModel.statusMessageRes.value)
            assertFalse(pro.isPro())
            verify(exactly = 0) { client.acknowledgePurchase(any(), any()) }
            purchaseUpdates.onPurchasesUpdated(result(ok), listOf(purchased()))
            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            assertFalse(billing.purchasePending.value)
            assertNull(viewModel.statusMessageRes.value)
        }

    private fun settingsScreen(): SettingsViewModel {
        val preferences = mockk<PreferencesManager>()
        every { preferences.preferences } returns MutableStateFlow(AppPreferences())
        every { preferences.privacyChoices } returns MutableStateFlow(null)
        return SettingsViewModel(preferences, billing, pro).also { viewModels.put("settings", it) }
    }

    @Test
    fun `return after external redemption refreshes an older unfinished query`() =
        runTest(dispatcher) {
            val beforeRedemption = deferInitialQuery()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            repeat(3) {
                billing.onPurchaseHostPaused()
                billing.refreshPurchasesOnResume()
            }
            coVerify(exactly = 1) { client.queryPurchasesAsync(any()) }

            beforeRedemption.complete(purchases(BillingClient.BillingResponseCode.OK))
            advanceUntilIdle()

            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }
        }

    @Test
    fun `ownership found on resume survives a fresh startup with Play unavailable`() =
        runTest(dispatcher) {
            var storedOwnership = false
            coEvery { ownershipCache.read() } answers { storedOwnership }
            val finishInitialWrite = CompletableDeferred<Unit>()
            coEvery { ownershipCache.write(any()) } coAnswers {
                val owned = firstArg<Boolean>()
                if (!owned) finishInitialWrite.await()
                storedOwnership = owned
            }
            val ok = result(BillingClient.BillingResponseCode.OK)
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok.responseCode)
            connection.onBillingSetupFinished(ok)
            assertFalse(pro.isPro())

            billing.onPurchaseHostPaused()
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(ok.responseCode, listOf(purchased()))
            billing.refreshPurchasesOnResume()
            runCurrent()
            assertEquals(ProStatus.PRO_PURCHASED, pro.proState.value.status)
            coVerify { ownershipCache.write(false) }
            finishInitialWrite.complete(Unit)
            runCurrent()
            assertTrue(storedOwnership)

            billing.destroy()
            billing = newBillingManager()
            val restartedPro =
                ProManager(
                    trial,
                    billing,
                    mockk {
                        every { active } returns
                            kotlinx.coroutines.flow.flowOf(false)
                    },
                )
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE)
            billing.initialize()
            restartedPro.initialize()
            connection.onBillingSetupFinished(ok)
            runCurrent()

            assertTrue(billing.purchaseQueryFailed.value)
            assertTrue(storedOwnership)
            assertEquals(ProStatus.PRO_PURCHASED, restartedPro.proState.value.status)
            assertTrue(restartedPro.proState.value.hasFeature(ProFeature.WIDGET, debugUnlockAllFeatures = false))
        }

    @Test
    fun `restore waiting for setup can recover after initial ownership query fails`() =
        runTest(dispatcher) {
            every { client.isReady } returns false
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()
            assertFalse(restore.isCompleted)

            coEvery { client.queryPurchasesAsync(any()) } returnsMany
                listOf(
                    purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE),
                    purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())),
                )
            every { client.isReady } returns true
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))

            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            assertTrue(billing.isProPurchased.value)
        }

    @Test
    fun `late cached ownership cannot override a successful empty Play query`() =
        runTest(dispatcher) {
            billing.destroy()
            val cached = CompletableDeferred<Boolean>()
            val cache = mockk<PurchaseOwnershipCache>(relaxed = true)
            coEvery { cache.read() } coAnswers { cached.await() }
            billing = newBillingManager(cache)
            billing.initialize()
            assertFalse(billing.purchaseStateReady.value)

            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            assertEquals(RestorePurchasesResult.NOT_FOUND, billing.restorePurchasesWithResult())
            assertTrue(billing.purchaseStateReady.value)

            cached.complete(true)
            runCurrent()
            assertFalse(billing.isProPurchased.value)
            coVerify(exactly = 1) { cache.write(false) }
        }

    @Test
    fun `cancelling the latest restore exposes recovery for unresolved initial ownership`() =
        runTest(dispatcher) {
            val initial = deferInitialQuery()
            val restoreResponse = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { restoreResponse.await() }
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }

            restore.cancelAndJoin()
            initial.complete(purchases(BillingClient.BillingResponseCode.OK))
            runCurrent()

            assertFalse(billing.purchaseStateReady.value)
            assertTrue(viewModel.purchaseQueryFailed.value)
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            billing.refreshPurchasesOnResume()
            runCurrent()

            assertTrue(billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertFalse(viewModel.purchaseQueryFailed.value)
        }

    @Test
    fun `late empty initial query cannot revoke a newer restored purchase`() =
        runTest(dispatcher) {
            val initial = deferInitialQuery()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))

            assertEquals(RestorePurchasesResult.RESTORED, billing.restorePurchasesWithResult())
            initial.complete(purchases(BillingClient.BillingResponseCode.OK))

            assertTrue(billing.isProPurchased.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
        }

    @Test
    fun `purchase callback supersedes an older query but confirmed absence can revoke it`() =
        runTest(dispatcher) {
            val initial = deferInitialQuery()

            val purchase = purchased()
            every { purchase.purchaseToken } returns "callback-test-token"
            billing.onPurchasesUpdated(result(BillingClient.BillingResponseCode.OK), listOf(purchase))
            initial.complete(purchases(BillingClient.BillingResponseCode.OK))
            assertTrue(billing.isProPurchased.value)

            assertTrue(billing.purchaseStateReady.value)
            assertFalse(billing.purchaseQueryFailed.value)

            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            assertEquals(RestorePurchasesResult.NOT_FOUND, billing.restorePurchasesWithResult())
            assertFalse(billing.isProPurchased.value)
        }

    @Test
    fun `late owned query cannot override a newer empty restore`() =
        runTest(dispatcher) {
            val initial = deferInitialQuery()
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)

            assertEquals(RestorePurchasesResult.NOT_FOUND, billing.restorePurchasesWithResult())
            initial.complete(purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())))

            assertFalse(billing.isProPurchased.value)
            assertTrue(billing.purchaseStateReady.value)
        }

    @Test
    fun `successful trial retry clears the previous start failure`() =
        runTest(dispatcher) {
            trialStates.value = TrialState()
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.TRIAL_NOT_STARTED, viewModel.proState.value.status)
            coEvery { trial.startTrial() } returns TrialStartResult.Failed

            viewModel.startTrial()

            assertEquals(com.finnvek.knittools.R.string.pro_trial_start_failed, viewModel.statusMessageRes.value)
            coEvery { trial.startTrial() } coAnswers {
                trialStates.value = TrialState(isActive = true, daysRemaining = 14, hasStarted = true)
                TrialStartResult.Started
            }

            viewModel.startTrial()

            assertEquals(ProStatus.TRIAL_ACTIVE, viewModel.proState.value.status)
            assertNull(viewModel.statusMessageRes.value)
        }

    @Test
    fun `initial failure then public restore resolves real Pro presentation`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            assertFalse(billing.purchaseStateReady.value)
            assertFalse(billing.isProPurchased.value)
            assertFalse(viewModel.proStateReady.value)
            assertTrue(viewModel.purchaseQueryFailed.value)
            val widgetReadiness = async { pro.initialStateReady.first { it } }

            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            assertEquals(RestorePurchasesResult.RESTORED, billing.restorePurchasesWithResult())

            assertTrue("Successful restore must resolve purchase readiness", billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
            assertFalse(viewModel.purchaseQueryFailed.value)
            assertTrue(widgetReadiness.await())
        }

    @Test
    fun `empty restore resolves expired trial presentation without granting Pro`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)

            viewModel.restorePurchases()
            advanceUntilIdle()

            assertTrue(viewModel.proStateReady.value)
            assertFalse(billing.isProPurchased.value)
            assertFalse(viewModel.proState.value.isPro)
            assertEquals(ProStatus.TRIAL_EXPIRED, viewModel.proState.value.status)
            assertEquals(com.finnvek.knittools.R.string.no_purchases_found, viewModel.statusMessageRes.value)
            assertFalse(viewModel.isRestoring.value)
            assertFalse(viewModel.purchaseQueryFailed.value)
            assertEquals(null, viewModel.selectedOffer.value)
            assertTrue(viewModel.productStatus.value is BillingProductStatus.Unavailable)
        }

    @Test
    fun `failed recovery releases busy guard and permits a successful retry`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val pending = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { pending.await() }
            viewModel.restorePurchases()
            viewModel.restorePurchases()
            assertTrue(viewModel.isRestoring.value)
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }
            pending.complete(purchases(BillingClient.BillingResponseCode.ERROR))
            assertFalse(viewModel.isRestoring.value)
            assertTrue(viewModel.purchaseQueryFailed.value)
            assertFalse(viewModel.proStateReady.value)
            assertFalse(billing.isProPurchased.value)

            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            viewModel.restorePurchases()
            assertFalse(viewModel.isRestoring.value)
            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
        }

    @Test
    fun `failed follow-up on resume preserves known purchased entitlement and readiness`() =
        runTest(dispatcher) {
            val owned = purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            coEvery { client.queryPurchasesAsync(any()) } returns owned
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            assertTrue(billing.isProPurchased.value)

            val beforeResume = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { beforeResume.await() }
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()
            billing.onPurchaseHostPaused()
            billing.refreshPurchasesOnResume()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE)
            beforeResume.complete(owned)

            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            advanceUntilIdle()

            coVerify(exactly = 3) { client.queryPurchasesAsync(any()) }
            assertTrue(billing.isProPurchased.value)
            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
            assertFalse(viewModel.purchaseQueryFailed.value)
        }

    @Test
    fun `pending and unrelated purchases resolve without granting entitlement`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val pending = purchased()
            every { pending.purchaseState } returns Purchase.PurchaseState.PENDING
            val unrelated = purchased()
            every { unrelated.products } returns listOf("another_product")
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(pending, unrelated))

            assertEquals(RestorePurchasesResult.PENDING, billing.restorePurchasesWithResult())

            assertTrue(viewModel.proStateReady.value)
            assertFalse(billing.isProPurchased.value)
            assertFalse(viewModel.proState.value.isPro)
            verify(exactly = 0) { client.acknowledgePurchase(any(), any()) }
        }

    @Test
    fun `late initial failure cannot undo successful overlapping restore`() =
        runTest(dispatcher) {
            val initial = deferInitialQuery()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))
            viewModel.restorePurchases()
            initial.complete(purchases(BillingClient.BillingResponseCode.ERROR))

            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
            assertFalse(viewModel.purchaseQueryFailed.value)
        }

    @Test
    fun `exhausted setup retries expose recovery and restore reconnects`() =
        runTest(dispatcher) {
            every { client.isReady } returns false
            every { client.startConnection(any()) } answers {
                val listener = firstArg<BillingClientStateListener>()
                listener.onBillingSetupFinished(result(BillingClient.BillingResponseCode.ERROR))
            }
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.ERROR))
            advanceUntilIdle()
            assertTrue(viewModel.purchaseQueryFailed.value)
            assertFalse(viewModel.proStateReady.value)

            viewModel.restorePurchases()
            advanceUntilIdle()
            assertFalse(viewModel.isRestoring.value)
            assertTrue(viewModel.purchaseQueryFailed.value)
            assertFalse(billing.purchaseStateReady.value)

            every { client.startConnection(any()) } answers {
                every { client.isReady } returns true
                val listener = firstArg<BillingClientStateListener>()
                listener.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            }
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            viewModel.restorePurchases()
            assertTrue(viewModel.isRestoring.value)
            advanceUntilIdle()
            assertTrue(viewModel.proStateReady.value)
            assertFalse(viewModel.isRestoring.value)
            assertEquals(com.finnvek.knittools.R.string.no_purchases_found, viewModel.statusMessageRes.value)
            assertFalse(viewModel.purchaseQueryFailed.value)
        }

    @Test
    fun `overlapping restores share one explicit connection attempt and its scheduled retry`() =
        runTest(dispatcher) {
            val failure = result(BillingClient.BillingResponseCode.ERROR)
            every { client.isReady } returns false
            every { client.startConnection(any()) } answers {
                firstArg<BillingClientStateListener>().onBillingSetupFinished(failure)
            }
            connection.onBillingSetupFinished(failure)
            advanceUntilIdle()
            verify(exactly = 3) { client.startConnection(any()) }

            every { client.startConnection(any()) } answers { connection = firstArg() }
            val first = async { billing.restorePurchasesWithResult() }
            val second = async { billing.restorePurchasesWithResult() }
            runCurrent()
            verify(exactly = 4) { client.startConnection(any()) }

            connection.onBillingSetupFinished(failure)
            advanceTimeBy(1_000)
            val third = async { billing.restorePurchasesWithResult() }
            runCurrent()
            verify(exactly = 4) { client.startConnection(any()) }

            advanceTimeBy(1_000)
            runCurrent()
            verify(exactly = 5) { client.startConnection(any()) }
            every { client.isReady } returns true
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            assertEquals(RestorePurchasesResult.FAILED, first.await())
            assertEquals(RestorePurchasesResult.FAILED, second.await())
            assertEquals(RestorePurchasesResult.NOT_FOUND, third.await())
            assertTrue(billing.purchaseStateReady.value)
        }

    @Test
    fun `settings restore propagates to existing Pro view model`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val settings = settingsScreen()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))

            settings.restorePurchases()

            assertFalse(settings.isRestoring.value)
            assertTrue(settings.proStateReady.value)
            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
        }

    // CPD-OFF: Keep callback ordering and virtual-time assertions local to each recovery race scenario.
    @Test
    fun `cancelled restore releases view model busy state without resolving purchase`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val pending = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { pending.await() }
            viewModel.restorePurchases()
            // CPD-ON
            assertTrue(viewModel.isRestoring.value)

            viewModels.clear()

            assertFalse(viewModel.isRestoring.value)
            assertFalse(billing.purchaseStateReady.value)
            assertFalse(billing.isProPurchased.value)
            assertTrue(billing.purchaseQueryFailed.value)
        }

    @Test
    fun `old restore and setup callbacks cannot write into a new lifecycle`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val oldConnection = connection
            val entered = CompletableDeferred<Unit>()
            val pending = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers {
                entered.complete(Unit)
                pending.await()
            }
            val restore = async { billing.restorePurchasesWithResult() }
            entered.await()
            billing.destroy()
            val nextClient = mockk<BillingClient>(relaxed = true)
            every { builder.build() } returns nextClient
            billing.initialize()
            oldConnection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            oldConnection.onBillingServiceDisconnected()
            pending.complete(purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())))

            assertEquals(RestorePurchasesResult.FAILED, restore.await())
            assertFalse(billing.purchaseStateReady.value)
            assertFalse(billing.isProPurchased.value)
            assertFalse(billing.purchaseQueryFailed.value)
            assertEquals(BillingProductStatus.Loading, billing.productStatus.value)
        }

    @Test
    fun `resume refresh cannot supersede an in flight restore`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            val entered = CompletableDeferred<Unit>()
            val pending = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers {
                entered.complete(Unit)
                pending.await()
            }
            val restore = async { billing.restorePurchasesWithResult() }
            entered.await()

            billing.refreshPurchasesOnResume()
            runCurrent()
            pending.complete(purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())))

            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            assertTrue(billing.isProPurchased.value)
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }
        }

    @Test
    fun `purchase updates from a retired client cannot affect its replacement`() =
        runTest(dispatcher) {
            val retiredUpdates = purchaseUpdates
            billing.destroy()
            val nextClient = mockk<BillingClient>(relaxed = true)
            every { builder.build() } returns nextClient
            billing.initialize()

            val ok = result(BillingClient.BillingResponseCode.OK)
            retiredUpdates.onPurchasesUpdated(ok, listOf(purchased()))
            assertFalse(billing.isProPurchased.value)
            assertFalse(billing.purchaseStateReady.value)

            retiredUpdates.onPurchasesUpdated(result(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED), null)
            coVerify(exactly = 0) { nextClient.queryPurchasesAsync(any()) }

            purchaseUpdates.onPurchasesUpdated(ok, listOf(purchased()))
            assertTrue(billing.isProPurchased.value)
            assertTrue(billing.purchaseStateReady.value)
        }

    @Test
    fun `already owned recovery resolves initial readiness`() =
        runTest(dispatcher) {
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))

            billing.onPurchasesUpdated(result(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED), null)

            assertTrue(viewModel.proStateReady.value)
            assertEquals(ProStatus.PRO_PURCHASED, viewModel.proState.value.status)
            assertFalse(viewModel.purchaseQueryFailed.value)
        }

    @Test
    fun `already owned launch result and its purchase callback share one recovery query`() =
        runTest(dispatcher) {
            val response = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { response.await() }
            val alreadyOwned = result(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED)

            billing.applyPurchaseFlowResult(alreadyOwned)
            billing.onPurchasesUpdated(alreadyOwned, null)
            coVerify(exactly = 1) { client.queryPurchasesAsync(any()) }
            assertFalse(billing.isProPurchased.value)

            response.complete(purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())))
            runCurrent()
            assertTrue(billing.isProPurchased.value)

            billing.onPurchasesUpdated(alreadyOwned, null)
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }
        }

    @Test
    fun `destroy cancels initial query and its followup product query`() =
        runTest(dispatcher) {
            val pending = CompletableDeferred<PurchasesResult>()
            var cancelled = false
            coEvery { client.queryPurchasesAsync(any()) } coAnswers {
                try {
                    pending.await()
                } finally {
                    cancelled = true
                }
            }
            connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))

            billing.destroy()

            assertTrue(cancelled)
            assertFalse(billing.purchaseStateReady.value)
            coVerify(exactly = 0) { client.queryProductDetails(any()) }
        }

    private fun deferInitialQuery(): CompletableDeferred<PurchasesResult> {
        val initial = CompletableDeferred<PurchasesResult>()
        coEvery { client.queryPurchasesAsync(any()) } coAnswers { initial.await() }
        connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
        return initial
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingCheckoutRecoveryTest : BillingRecoveryFixture() {
    @Test
    fun `return without callback retries a failed query and releases an empty connected checkout`() =
        runTest(dispatcher) {
            startCheckout()
            billing.onPurchaseHostPaused()
            coEvery { client.queryPurchasesAsync(any()) } returnsMany
                listOf(
                    purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE),
                    purchases(BillingClient.BillingResponseCode.OK),
                )
            billing.refreshPurchasesOnResume()
            runCurrent()
            assertTrue(billing.purchaseFlowInFlight.value)
            advanceUntilIdle()
            assertFalse(billing.purchaseFlowInFlight.value)
            assertFalse(billing.isProPurchased.value)
        }

    @Test
    fun `disconnected checkout unlocks only after host return and ownership reconciliation`() =
        runTest(dispatcher) {
            val activity = startCheckout()
            billing.onPurchaseHostPaused()
            connection.onBillingServiceDisconnected()
            billing.restorePurchasesWithResult()
            assertTrue(billing.purchaseFlowInFlight.value)

            val resumedOwnership = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { resumedOwnership.await() }
            billing.refreshPurchasesOnResume()
            runCurrent()
            assertTrue(billing.purchaseFlowInFlight.value)
            resumedOwnership.complete(purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE))
            runCurrent()
            assertTrue(billing.purchaseFlowInFlight.value)
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            advanceUntilIdle()

            assertFalse(billing.purchaseFlowInFlight.value)
            billing.retryProductDetails()
            runCurrent()
            billing.launchPurchaseFlow(activity, billing.selectedOffer.value)
            verify(exactly = 2) { client.launchBillingFlow(activity, any()) }
        }

    @Test
    fun emptyOwnershipBeforeDisconnectCannotClearReturnedCheckout() =
        runTest(dispatcher) {
            startCheckout()
            billing.onPurchaseHostPaused()
            val oldQuery = CompletableDeferred<PurchasesResult>()
            val freshQuery = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { oldQuery.await() }
            billing.refreshPurchasesOnResume()
            runCurrent()
            connection.onBillingServiceDisconnected()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { freshQuery.await() }
            oldQuery.complete(purchases(BillingClient.BillingResponseCode.OK))
            runCurrent()
            assertTrue(billing.purchaseFlowInFlight.value)
            freshQuery.complete(purchases(BillingClient.BillingResponseCode.OK))
            advanceUntilIdle()
            assertFalse(billing.purchaseFlowInFlight.value)
        }

    @Test
    fun `owned purchase after host return finishes a connected checkout`() =
        runTest(dispatcher) {
            startCheckout()
            billing.onPurchaseHostPaused()
            coEvery { client.queryPurchasesAsync(any()) } returns
                purchases(BillingClient.BillingResponseCode.OK, listOf(purchased()))

            billing.refreshPurchasesOnResume()
            runCurrent()

            assertTrue(billing.isProPurchased.value)
            assertFalse(billing.purchaseFlowInFlight.value)
        }

    @Test
    fun `failed query started before return cannot strand disconnected checkout`() = checkInterruptedQuery(false)

    @Test
    fun `cancelled query started before return cannot strand disconnected checkout`() = checkInterruptedQuery(true)

    private fun checkInterruptedQuery(cancel: Boolean) =
        runTest(dispatcher) {
            startCheckout()
            billing.onPurchaseHostPaused()
            connection.onBillingServiceDisconnected()
            val response = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { response.await() }
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()
            billing.refreshPurchasesOnResume()
            runCurrent()
            coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
            if (cancel) {
                restore.cancelAndJoin()
            } else {
                response.complete(purchases(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE))
                assertEquals(RestorePurchasesResult.FAILED, restore.await())
            }
            assertTrue(billing.purchaseFlowInFlight.value)
            advanceUntilIdle()
            assertFalse(billing.purchaseFlowInFlight.value)
        }

    @Test
    fun `failed checkout launch releases the purchase guard for an explicit retry`() =
        runTest(dispatcher) {
            val activity = prepareCheckout()
            val quote = billing.selectedOffer.value
            every { client.launchBillingFlow(activity, any()) } throws IllegalStateException("Cannot launch")
            val message = async { billing.purchaseMessages.first() }
            runCurrent()
            billing.launchPurchaseFlow(activity, quote)
            assertEquals(BillingUserMessage.PURCHASE_FAILED, message.await())
            assertFalse(billing.purchaseFlowInFlight.value)
            assertFalse(billing.isProPurchased.value)
            verify(exactly = 1) { client.launchBillingFlow(activity, any()) }

            every { client.launchBillingFlow(activity, any()) } returns result(BillingClient.BillingResponseCode.OK)
            billing.launchPurchaseFlow(activity, quote)
            assertTrue(billing.purchaseFlowInFlight.value)
            verify(exactly = 2) { client.launchBillingFlow(activity, any()) }
        }

    private fun TestScope.startCheckout(): Activity {
        val activity = prepareCheckout()
        billing.launchPurchaseFlow(activity, billing.selectedOffer.value)
        assertTrue(billing.purchaseFlowInFlight.value)
        return activity
    }

    private fun TestScope.prepareCheckout(): Activity {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        val activity = mockk<Activity>()
        val ok = result(BillingClient.BillingResponseCode.OK)
        every { client.launchBillingFlow(activity, any()) } returns ok
        val offer =
            mockk<ProductDetails.OneTimePurchaseOfferDetails>(relaxed = true) {
                every { offerId } returns null
                every { formattedPrice } returns "EUR 9.99"
                every { priceAmountMicros } returns 9_990_000L
                every { priceCurrencyCode } returns "EUR"
                every { validTimeWindow } returns null
                every { limitedQuantityInfo } returns null
                every { fullPriceMicros } returns null
                every { rentalDetails } returns null
                every { preorderDetails } returns null
            }
        val product =
            mockk<ProductDetails>(relaxed = true) {
                every { productId } returns BillingManager.PRODUCT_ID
                every { productType } returns BillingClient.ProductType.INAPP
                every { oneTimePurchaseOfferDetailsList } returns listOf(offer)
            }
        coEvery { client.queryPurchasesAsync(any()) } returns purchases(BillingClient.BillingResponseCode.OK)
        coEvery { client.queryProductDetails(any()) } returns ProductDetailsResult(ok, listOf(product))
        connection.onBillingSetupFinished(ok)
        runCurrent()
        return activity
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingAcknowledgementRecoveryTest : BillingRecoveryFixture() {
    @Test
    fun `temporary empty acknowledgement query cannot erase payment and background retry confirms it`() =
        runTest(dispatcher) {
            val ok = BillingClient.BillingResponseCode.OK
            val callbacks = startAcknowledgementLifecycle(client)
            verify(exactly = 1) { recoveryScheduler.schedule() }
            callbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            val record = purchased()
            every { record.isAcknowledged } returns false
            every { record.purchaseToken } returns "test-token"
            coEvery { client.queryPurchasesAsync(any()) } returnsMany
                listOf(purchases(ok), purchases(ok, listOf(record)))
            advanceTimeBy(6_001)
            assertEquals(2, callbacks.size)
            assertTrue(billing.isProPurchased.value)
            coVerify(exactly = 0) { ownershipCache.write(false) }
            assertFalse(billing.recoverAcknowledgement())
            callbacks.last().onAcknowledgePurchaseResponse(result(ok))
            assertTrue(billing.recoverAcknowledgement())
            assertEquals(2, callbacks.size)
        }

    @Test
    fun `lost acknowledgement callback releases its guard and a late error cannot affect the new attempt`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            advanceTimeBy(35_001)
            assertEquals(2, callbacks.size)
            callbacks.first().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            callbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
            advanceUntilIdle()
            assertTrue(billing.recoverAcknowledgement())
            assertEquals(2, callbacks.size)
        }

    @Test
    fun `acknowledgement retry waits for an explicit restore to finish`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            callbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            val restoreResponse = CompletableDeferred<PurchasesResult>()
            coEvery { client.queryPurchasesAsync(any()) } coAnswers { restoreResponse.await() }
            val restore = async { billing.restorePurchasesWithResult() }
            runCurrent()

            advanceTimeBy(5_001)
            runCurrent()
            coVerify(exactly = 2) { client.queryPurchasesAsync(any()) }

            restoreResponse.complete(purchases(BillingClient.BillingResponseCode.OK, listOf(purchased())))
            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            advanceTimeBy(5_000)
            runCurrent()
            coVerify(exactly = 3) { client.queryPurchasesAsync(any()) }
        }

    @Test
    fun `stale transient acknowledgement cannot retry or release current in flight purchase`() =
        runTest(dispatcher) {
            val oldCallbacks = startAcknowledgementLifecycle(client)
            val nextClient = mockk<BillingClient>(relaxed = true)
            val currentCallbacks = startAcknowledgementLifecycle(nextClient)

            oldCallbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            assertTrue(billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertFalse(billing.purchaseQueryFailed.value)
            advanceTimeBy(5_001)
            runCurrent()

            coVerify(exactly = 1) { nextClient.queryPurchasesAsync(any()) }
            coVerify(exactly = 1) { nextClient.queryProductDetails(any()) }
            verify(exactly = 1) { nextClient.startConnection(any()) }
            assertEquals(RestorePurchasesResult.RESTORED, billing.restorePurchasesWithResult())
            assertEquals(1, currentCallbacks.size)
            verify(exactly = 1) { client.acknowledgePurchase(any(), any()) }

            currentCallbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
            billing.restorePurchasesWithResult()
            advanceUntilIdle()
            assertEquals(1, currentCallbacks.size)
            coVerify(exactly = 3) { nextClient.queryPurchasesAsync(any()) }
        }

    @Test
    fun `stale permanent acknowledgement cannot release current in flight purchase`() =
        runTest(dispatcher) {
            val oldCallbacks = startAcknowledgementLifecycle(client)
            val currentCallbacks = startAcknowledgementLifecycle(mockk(relaxed = true))

            oldCallbacks
                .single()
                .onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.DEVELOPER_ERROR))
            billing.restorePurchasesWithResult()

            assertEquals(1, currentCallbacks.size)
            assertTrue(billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertFalse(billing.purchaseQueryFailed.value)
        }

    @Test
    fun `stale successful acknowledgement cannot mark current token completed`() =
        runTest(dispatcher) {
            val oldCallbacks = startAcknowledgementLifecycle(client)
            val currentCallbacks = startAcknowledgementLifecycle(mockk(relaxed = true))

            oldCallbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
            currentCallbacks
                .single()
                .onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.DEVELOPER_ERROR))
            billing.restorePurchasesWithResult()

            assertEquals(2, currentCallbacks.size)
            currentCallbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
            billing.restorePurchasesWithResult()
            assertEquals(2, currentCallbacks.size)
            assertTrue(billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertFalse(billing.purchaseQueryFailed.value)
        }

    @Test
    fun `destroy cancels scheduled acknowledgement retry`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            callbacks.single().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            billing.destroy()
            val nextClient = mockk<BillingClient>(relaxed = true)
            val nextCallbacks = startAcknowledgementLifecycle(nextClient)
            advanceTimeBy(5_001)
            runCurrent()

            assertEquals(1, nextCallbacks.size)
            coVerify(exactly = 1) { client.queryPurchasesAsync(any()) }
            coVerify(exactly = 1) { nextClient.queryPurchasesAsync(any()) }
        }

    @Test
    fun `completed acknowledgement belongs to one lifecycle`() =
        runTest(dispatcher) {
            repeat(3) {
                val callbacks = startAcknowledgementLifecycle(mockk(relaxed = true))
                repeat(3) { retry ->
                    assertEquals(retry + 1, callbacks.size)
                    callbacks
                        .last()
                        .onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
                    advanceTimeBy(5_001)
                    runCurrent()
                }
                assertEquals(4, callbacks.size)
                callbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
                billing.restorePurchasesWithResult()
                assertEquals(4, callbacks.size)
            }
        }

    @Test
    fun `exhausted acknowledgement retry budget resets in the next lifecycle`() =
        runTest(dispatcher) {
            repeat(2) {
                val callbacks = startAcknowledgementLifecycle(mockk(relaxed = true))
                repeat(4) { attempt ->
                    assertEquals(attempt + 1, callbacks.size)
                    callbacks
                        .last()
                        .onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
                    advanceTimeBy(5_001)
                    runCurrent()
                }
                assertEquals(4, callbacks.size)
                advanceUntilIdle()
                assertEquals(4, callbacks.size)
            }
        }

    @Test
    fun `explicit restore can acknowledge after automatic retries are exhausted`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            repeat(4) {
                callbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
                advanceTimeBy(5_001)
                runCurrent()
            }
            assertEquals(4, callbacks.size)

            assertEquals(RestorePurchasesResult.RESTORED, billing.restorePurchasesWithResult())
            assertEquals(5, callbacks.size)
            callbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.NETWORK_ERROR))
            advanceUntilIdle()
            assertEquals("An explicit retry must not restart automatic retry loops", 5, callbacks.size)

            billing.restorePurchasesWithResult()
            assertEquals(6, callbacks.size)
            callbacks.last().onAcknowledgePurchaseResponse(result(BillingClient.BillingResponseCode.OK))
            billing.restorePurchasesWithResult()
            assertEquals("Confirmed purchases must not be acknowledged twice", 6, callbacks.size)
        }

    @Test
    fun `worker success acknowledgement is confined across lifecycle replacement`() =
        verifyWorkerAcknowledgement(BillingClient.BillingResponseCode.OK)

    @Test
    fun `worker transient acknowledgement is confined across lifecycle replacement`() =
        verifyWorkerAcknowledgement(BillingClient.BillingResponseCode.NETWORK_ERROR)

    @Test
    fun `worker permanent acknowledgement is confined across lifecycle replacement`() =
        verifyWorkerAcknowledgement(BillingClient.BillingResponseCode.DEVELOPER_ERROR)

    private fun verifyWorkerAcknowledgement(responseCode: Int) =
        runTest(dispatcher) {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val mainThread = Thread.currentThread()
            val responseThread = AtomicReference<Thread>()
            val response = mockk<BillingResult>()
            every { response.responseCode } answers {
                responseThread.set(Thread.currentThread())
                responseCode
            }
            val worker = Executors.newSingleThreadExecutor()
            try {
                val oldCallbacks = startAcknowledgementLifecycle(client)
                runCurrent()
                val oldCallback = oldCallbacks.single()
                worker.submit { oldCallback.onAcknowledgePurchaseResponse(response) }.get(5, TimeUnit.SECONDS)
                assertEquals("Worker must not process acknowledgement state", null, responseThread.get())

                val nextClient = mockk<BillingClient>(relaxed = true)
                val currentCallbacks = startAcknowledgementLifecycle(nextClient)
                runCurrent()
                worker.submit { oldCallback.onAcknowledgePurchaseResponse(response) }.get(5, TimeUnit.SECONDS)
                runCurrent()
                // CPD-OFF: Keep callback ordering and virtual-time assertions local to each recovery race scenario.
                assertEquals("Stale response must be rejected before processing", null, responseThread.get())
                advanceTimeBy(5_001)
                runCurrent()
                coVerify(exactly = 1) { nextClient.queryPurchasesAsync(any()) }
                coVerify(exactly = 1) { nextClient.queryProductDetails(any()) }
                verify(exactly = 1) { nextClient.startConnection(any()) }
                billing.restorePurchasesWithResult()
                // CPD-ON
                assertEquals(1, currentCallbacks.size)

                val currentCallback = currentCallbacks.single()
                worker.submit { currentCallback.onAcknowledgePurchaseResponse(response) }.get(5, TimeUnit.SECONDS)
                assertEquals(null, responseThread.get())
                runCurrent()
                assertEquals(mainThread, responseThread.get())
                advanceTimeBy(5_001)
                runCurrent()
                billing.restorePurchasesWithResult()
                assertEquals(if (responseCode == BillingClient.BillingResponseCode.OK) 1 else 2, currentCallbacks.size)
                assertTrue(billing.purchaseStateReady.value)
                assertTrue(billing.isProPurchased.value)
                assertFalse(billing.purchaseQueryFailed.value)
            } finally {
                worker.shutdownNow()
                assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
            }
        }

    @Test
    fun `worker acknowledgement keeps in flight guard until Main handles result`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))

            deliverOnWorker(callbacks.single(), result(BillingClient.BillingResponseCode.DEVELOPER_ERROR))
            billing.restorePurchasesWithResult()
            assertEquals("Worker must not release the in-flight guard", 1, callbacks.size)

            runCurrent()
            billing.restorePurchasesWithResult()
            assertEquals(2, callbacks.size)
            deliverOnWorker(callbacks.last(), result(BillingClient.BillingResponseCode.OK))
            runCurrent()
            billing.restorePurchasesWithResult()
            assertEquals(2, callbacks.size)
        }

    @Test
    fun `queued worker success cannot complete replacement lifecycle token`() =
        verifyQueuedWorkerCallback(BillingClient.BillingResponseCode.OK)

    @Test
    fun `queued worker transient failure cannot retry replacement lifecycle`() =
        verifyQueuedWorkerCallback(BillingClient.BillingResponseCode.NETWORK_ERROR)

    @Test
    fun `queued worker permanent failure cannot release replacement lifecycle guard`() =
        verifyQueuedWorkerCallback(BillingClient.BillingResponseCode.DEVELOPER_ERROR)

    private fun verifyQueuedWorkerCallback(responseCode: Int) =
        runTest(dispatcher) {
            val oldCallbacks = startAcknowledgementLifecycle(client)
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val oldResult = mockk<BillingResult>()
            every { oldResult.responseCode } returns responseCode

            deliverOnWorker(oldCallbacks.single(), oldResult)
            verify(exactly = 0) { oldResult.responseCode }

            val nextClient = mockk<BillingClient>(relaxed = true)
            val currentCallbacks = startAcknowledgementLifecycle(nextClient)
            billing.restorePurchasesWithResult()
            assertEquals(1, currentCallbacks.size)
            runCurrent()

            deliverOnWorker(oldCallbacks.single(), oldResult)
            runCurrent()
            advanceTimeBy(5_001)
            runCurrent()
            verify(exactly = 0) { oldResult.responseCode }
            coVerify(exactly = 2) { nextClient.queryPurchasesAsync(any()) }
            coVerify(exactly = 1) { nextClient.queryProductDetails(any()) }
            billing.restorePurchasesWithResult()
            assertEquals(1, currentCallbacks.size)

            deliverOnWorker(currentCallbacks.single(), result(BillingClient.BillingResponseCode.DEVELOPER_ERROR))
            runCurrent()
            billing.restorePurchasesWithResult()
            assertEquals("Old success must not mark the replacement token completed", 2, currentCallbacks.size)
            deliverOnWorker(currentCallbacks.last(), result(BillingClient.BillingResponseCode.OK))
            runCurrent()
            billing.restorePurchasesWithResult()
            assertEquals(2, currentCallbacks.size)
            assertTrue(billing.purchaseStateReady.value)
            assertTrue(billing.isProPurchased.value)
            assertFalse(billing.purchaseQueryFailed.value)
        }

    @Test
    fun `current worker transient failures retain five second delay and three retry budget`() =
        runTest(dispatcher) {
            val callbacks = startAcknowledgementLifecycle(client)
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            repeat(4) { attempt ->
                deliverOnWorker(callbacks.last(), result(BillingClient.BillingResponseCode.NETWORK_ERROR))
                runCurrent()
                advanceTimeBy(4_999)
                runCurrent()
                assertEquals(attempt + 1, callbacks.size)
                advanceTimeBy(1)
                runCurrent()
                assertEquals(minOf(attempt + 2, 4), callbacks.size)
            }
            advanceUntilIdle()
            coVerify(exactly = 4) { client.queryPurchasesAsync(any()) }
            assertEquals(4, callbacks.size)
        }

    private fun deliverOnWorker(
        callback: AcknowledgePurchaseResponseListener,
        result: BillingResult,
    ) {
        val delivery = FutureTask { callback.onAcknowledgePurchaseResponse(result) }
        val worker = Thread(delivery, "Fake-PlayBillingLibrary-worker")
        worker.start()
        try {
            delivery.get(5, TimeUnit.SECONDS)
        } catch (timeout: java.util.concurrent.TimeoutException) {
            delivery.cancel(true)
            throw timeout
        } finally {
            worker.join(5_000)
            assertFalse("Callback worker must finish", worker.isAlive)
        }
    }

    private fun startAcknowledgementLifecycle(target: BillingClient): MutableList<AcknowledgePurchaseResponseListener> {
        billing.destroy()
        val callbacks = mutableListOf<AcknowledgePurchaseResponseListener>()
        val purchase = purchased()
        every { purchase.isAcknowledged } returns false
        every { purchase.purchaseToken } returns "test-token"
        every { builder.build() } returns target
        every { target.isReady } returns true
        every { target.startConnection(any()) } answers { connection = firstArg() }
        every { target.acknowledgePurchase(any(), any()) } answers {
            callbacks.add(secondArg())
        }
        coEvery { target.queryPurchasesAsync(any()) } returns
            purchases(BillingClient.BillingResponseCode.OK, listOf(purchase))
        coEvery { target.queryProductDetails(any()) } returns
            ProductDetailsResult(result(BillingClient.BillingResponseCode.OK), emptyList())
        billing.initialize()
        connection.onBillingSetupFinished(result(BillingClient.BillingResponseCode.OK))
        return callbacks
    }
}
