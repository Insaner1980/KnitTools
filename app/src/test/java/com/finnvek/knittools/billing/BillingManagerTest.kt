package com.finnvek.knittools.billing

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import com.android.billingclient.api.AcknowledgePurchaseResponseListener
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResult
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesResult
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.finnvek.knittools.ProjectSourceFiles
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
abstract class BillingManagerTestFixture {
    private val testDispatcher = UnconfinedTestDispatcher()
    protected val context = mockk<Context>(relaxed = true)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        unmockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
        unmockkStatic(TextUtils::class)
        Dispatchers.resetMain()
    }

    protected fun createManager(billingClient: BillingClient): BillingManager =
        BillingManager(context, CoroutineScope(Dispatchers.Main.immediate)).also { manager ->
            every { billingClient.isReady } returns true
            val field = BillingManager::class.java.getDeclaredField("billingClient")
            field.isAccessible = true
            field.set(manager, billingClient)
        }

    protected fun billingResult(responseCode: Int): BillingResult =
        BillingResult
            .newBuilder()
            .setResponseCode(responseCode)
            .setDebugMessage("test")
            .build()

    protected fun proPurchase(purchaseState: Int = 0): Purchase =
        Purchase(
            """
            {
              "orderId": "GPA.1234-5678-9012-34567",
              "packageName": "com.finnvek.knittools",
              "productId": "${BillingManager.PRODUCT_ID}",
              "purchaseTime": 1700000000000,
              "purchaseState": $purchaseState,
              "purchaseToken": "token",
              "quantity": 1,
              "acknowledged": false
            }
            """.trimIndent(),
            "signature",
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingManagerTest : BillingManagerTestFixture() {
    @Test
    fun `price refresh reconciles a cancelled pending purchase and destroy clears pending state`() =
        runTest {
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val client = mockk<BillingClient>(relaxed = true)
            val ok = billingResult(BillingClient.BillingResponseCode.OK)
            coEvery { client.queryPurchasesAsync(any()) } returns PurchasesResult(ok, emptyList())
            coEvery { client.queryProductDetails(any()) } returns ProductDetailsResult(ok, emptyList())
            val manager = createManager(client)
            manager.onPurchasesUpdated(ok, listOf(proPurchase(purchaseState = 4)))
            assertTrue(manager.purchasePending.value)
            manager.retryProductDetails()
            runCurrent()
            assertFalse(manager.purchasePending.value)
            coVerify(exactly = 1) { client.queryPurchasesAsync(any()) }
            manager.onPurchasesUpdated(ok, listOf(proPurchase(purchaseState = 4)))
            manager.destroy()
            assertFalse(manager.purchasePending.value)
        }

    @Test
    fun `billing client enables automatic service reconnection`() {
        val source =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt",
            )

        assertTrue(source.contains(".enableAutoServiceReconnection()"))
    }

    @Test
    fun `billing disconnect keeps the quote and refreshes it through auto reconnection`() {
        val source =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt",
            )
        val disconnectHandler =
            source
                .substringAfter("override fun onBillingServiceDisconnected()")
                .substringBefore("refreshPurchaseOwnership()", missingDelimiterValue = "")

        assertTrue(disconnectHandler.contains("retryProductDetails()"))
        assertFalse(disconnectHandler.contains("resetProductDetails"))
    }

    @Test
    fun `purchase flow passes selected one time offer token`() {
        val source =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt",
            )

        assertTrue(source.contains("val offer ="))
        assertTrue(source.contains("billingFlowParams(details, offer.offerToken)"))
        assertTrue(source.contains("if (offerToken.isNotBlank()) setOfferToken(offerToken)"))
    }

    @Test
    fun `purchase flow ignores repeated launch until billing callback`() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        val billingClient = mockk<BillingClient>(relaxed = true)
        val activity = mockk<Activity>(relaxed = true)
        val product = mockk<ProductDetails>(relaxed = true)
        val offer = oneTimeOffer("regular", "", null, 2_000_000L)
        every { product.productId } returns BillingManager.PRODUCT_ID
        every { product.productType } returns BillingClient.ProductType.INAPP
        every { product.oneTimePurchaseOfferDetailsList } returns listOf(offer)
        every { product.oneTimePurchaseOfferDetails } returns offer
        every { billingClient.launchBillingFlow(activity, any()) } returns
            billingResult(BillingClient.BillingResponseCode.OK)
        val manager = createManager(billingClient)
        manager.applyProductDetailsResult(
            ProductDetailsResult(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(product),
            ),
        )

        val displayedOffer = manager.selectedOffer.value
        manager.launchPurchaseFlow(activity, displayedOffer)
        manager.launchPurchaseFlow(activity, displayedOffer)

        assertTrue(manager.purchaseFlowInFlight.value)
        verify(exactly = 1) { billingClient.launchBillingFlow(activity, any()) }

        manager.onPurchasesUpdated(
            billingResult(BillingClient.BillingResponseCode.USER_CANCELED),
            null,
        )

        assertFalse(manager.purchaseFlowInFlight.value)
        manager.launchPurchaseFlow(activity, displayedOffer)
        verify(exactly = 2) { billingClient.launchBillingFlow(activity, any()) }
    }

    @Test
    fun `checkout ignores a visible offer once ownership has been confirmed`() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        val client = mockk<BillingClient>(relaxed = true)
        val manager = createManager(client)
        val ok = billingResult(BillingClient.BillingResponseCode.OK)
        manager.applyProductDetailsResult(productResult(launchProduct(1_000, 2_000)))
        val displayedOffer = checkNotNull(manager.selectedOffer.value)
        manager.onPurchasesUpdated(ok, listOf(proPurchase()))
        assertTrue(manager.isProPurchased.value)

        manager.launchPurchaseFlow(mockk<Activity>(), displayedOffer)

        verify(exactly = 0) { client.launchBillingFlow(any(), any()) }
        manager.destroy()
    }

    @Test
    fun `billing setup failure retries connection before marking product unavailable`() {
        val source =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt",
            )

        assertTrue(source.contains("private fun startBillingConnection()"))
        assertTrue(source.contains("private fun scheduleConnectionRetry(): Boolean"))
        assertTrue(source.contains("if (scheduleConnectionRetry())"))
        assertTrue(source.contains("private const val CONNECTION_MAX_ATTEMPTS = 3"))
    }

    @Test
    fun `failed acknowledgement retries are bounded`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            val purchase = proPurchase()
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returns
                PurchasesResult(
                    billingResult(BillingClient.BillingResponseCode.OK),
                    listOf(purchase),
                )
            every { billingClient.acknowledgePurchase(any(), any()) } answers {
                secondArg<AcknowledgePurchaseResponseListener>().onAcknowledgePurchaseResponse(
                    billingResult(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE),
                )
            }
            val manager = createManager(billingClient)

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(purchase),
            )
            advanceUntilIdle()

            verify(exactly = 4) { billingClient.acknowledgePurchase(any(), any()) }
        }

    @Test
    fun `terminal acknowledgement failure is not retried`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            val purchase = proPurchase()
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returns
                PurchasesResult(billingResult(BillingClient.BillingResponseCode.OK), listOf(purchase))
            every { billingClient.acknowledgePurchase(any(), any()) } answers {
                secondArg<AcknowledgePurchaseResponseListener>().onAcknowledgePurchaseResponse(
                    billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR),
                )
            }
            val manager = createManager(billingClient)

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(purchase),
            )
            advanceUntilIdle()

            verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
            coVerify(exactly = 0) { billingClient.queryPurchasesAsync(any()) }
        }

    @Test
    fun `acknowledgement recovery retries after the scheduled query fails`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            val purchase = proPurchase()
            val ok = billingResult(BillingClient.BillingResponseCode.OK)
            val error = billingResult(BillingClient.BillingResponseCode.NETWORK_ERROR)
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returnsMany
                listOf(PurchasesResult(error, emptyList()), PurchasesResult(ok, listOf(purchase)))
            val responses = listOf(error, ok).iterator()
            every { billingClient.acknowledgePurchase(any(), any()) } answers {
                secondArg<AcknowledgePurchaseResponseListener>().onAcknowledgePurchaseResponse(responses.next())
            }
            val manager = createManager(billingClient)

            manager.onPurchasesUpdated(ok, listOf(purchase))
            advanceUntilIdle()

            coVerify(exactly = 2) { billingClient.queryPurchasesAsync(any()) }
            verify(exactly = 2) { billingClient.acknowledgePurchase(any(), any()) }
        }

    @Test
    fun `successful pro purchase marks pro purchased`() {
        val billingClient = mockk<BillingClient>(relaxed = true)
        val manager = createManager(billingClient)

        manager.onPurchasesUpdated(
            billingResult(BillingClient.BillingResponseCode.OK),
            listOf(proPurchase()),
        )

        assertTrue(manager.isProPurchased.value)
        verify { billingClient.acknowledgePurchase(any(), any()) }
    }

    @Test
    fun `duplicate purchase callbacks acknowledge the same token only once`() {
        val billingClient = mockk<BillingClient>(relaxed = true)
        every { billingClient.acknowledgePurchase(any(), any()) } answers {
            secondArg<AcknowledgePurchaseResponseListener>().onAcknowledgePurchaseResponse(
                billingResult(BillingClient.BillingResponseCode.OK),
            )
        }
        val manager = createManager(billingClient)
        val purchase = proPurchase()

        manager.onPurchasesUpdated(billingResult(BillingClient.BillingResponseCode.OK), listOf(purchase))
        manager.onPurchasesUpdated(billingResult(BillingClient.BillingResponseCode.OK), listOf(purchase))

        verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
    }

    @Test
    fun `pending pro purchase does not grant entitlement and reports pending state`() =
        runTest {
            mockkStatic(TextUtils::class)
            every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
            val billingClient = mockk<BillingClient>(relaxed = true)
            val manager = createManager(billingClient)
            manager.applyProductDetailsResult(productResult(launchProduct(1_000, 2_000)))
            val displayedOffer = checkNotNull(manager.selectedOffer.value)
            val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(proPurchase(purchaseState = 4)),
            )

            assertFalse(manager.isProPurchased.value)
            assertEquals(BillingUserMessage.PURCHASE_PENDING, message.await())
            assertTrue(manager.purchasePending.value)
            manager.launchPurchaseFlow(mockk<Activity>(), displayedOffer)
            verify(exactly = 0) { billingClient.launchBillingFlow(any(), any()) }
            verify(exactly = 0) { billingClient.acknowledgePurchase(any(), any()) }
            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(proPurchase()),
            )
            assertFalse(manager.purchasePending.value)
            assertTrue(manager.isProPurchased.value)
            manager.destroy()
        }

    @Test
    fun `restore succeeds when a newer purchase callback confirms ownership`() =
        runTest {
            mockkStatic(TextUtils::class)
            every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val billingClient = mockk<BillingClient>(relaxed = true)
            val queryResult = CompletableDeferred<PurchasesResult>()
            coEvery { billingClient.queryPurchasesAsync(any()) } coAnswers { queryResult.await() }
            val manager = createManager(billingClient)
            try {
                val restore = async { manager.restorePurchasesWithResult() }
                runCurrent()
                coVerify(exactly = 1) { billingClient.queryPurchasesAsync(any()) }
                val ok = billingResult(BillingClient.BillingResponseCode.OK)
                manager.onPurchasesUpdated(ok, listOf(proPurchase()))
                queryResult.complete(PurchasesResult(ok, emptyList()))

                assertEquals(RestorePurchasesResult.RESTORED, restore.await())
                assertTrue(manager.isProPurchased.value)
            } finally {
                queryResult.cancel()
                manager.destroy()
            }
        }

    @Test
    fun `pending callback replaces the initial query and an older response cannot clear the pending purchase`() =
        runTest {
            mockkStatic(TextUtils::class)
            every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val billingClient = mockk<BillingClient>(relaxed = true)
            val queryResult = CompletableDeferred<PurchasesResult>()
            coEvery { billingClient.queryPurchasesAsync(any()) } coAnswers { queryResult.await() }
            val manager = createManager(billingClient)
            val restore = async { manager.restorePurchasesWithResult() }
            runCurrent()

            val pendingPurchase = proPurchase(purchaseState = 4)
            val ok = billingResult(BillingClient.BillingResponseCode.OK)
            coEvery { billingClient.queryPurchasesAsync(any()) } returns PurchasesResult(ok, listOf(pendingPurchase))
            manager.applyProductDetailsResult(productResult(launchProduct(1_000, 2_000)))
            val displayedOffer = checkNotNull(manager.selectedOffer.value)
            manager.onPurchasesUpdated(
                ok,
                listOf(pendingPurchase),
            )
            queryResult.complete(PurchasesResult(ok, emptyList()))
            restore.await()
            runCurrent()

            assertTrue(manager.purchaseStateReady.value)
            assertFalse(manager.isProPurchased.value)
            assertTrue(manager.purchasePending.value)
            manager.launchPurchaseFlow(mockk<Activity>(), displayedOffer)
            verify(exactly = 0) { billingClient.launchBillingFlow(any(), any()) }
            manager.destroy()
        }

    @Test
    fun `expired cached quote refreshes without launching the higher price on the same tap`() =
        runTest {
            mockkStatic(TextUtils::class)
            every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val client = mockk<BillingClient>(relaxed = true)
            val activity = mockk<Activity>(relaxed = true)
            every { client.launchBillingFlow(activity, any()) } returns
                billingResult(BillingClient.BillingResponseCode.OK)
            val manager = createManager(client)
            val product = launchProduct(1_000, 2_000)
            coEvery { client.queryProductDetails(any()) } returns productResult(product)
            manager.applyProductDetailsResult(productResult(product))
            // Simulate a cached timed snapshot whose wall-clock deadline has passed.
            val selected = BillingManager::class.java.getDeclaredField("_selectedOffer").apply { isAccessible = true }

            @Suppress("UNCHECKED_CAST")
            val quote = selected.get(manager) as kotlinx.coroutines.flow.MutableStateFlow<SelectedOneTimeOffer?>
            quote.value =
                SelectedOneTimeOffer(
                    "$9.99",
                    "launch-token",
                    9_990_000,
                    "USD",
                    launchDetails = LaunchOfferDetails(1, 2, 14_990_000),
                )
            assertPurchaseBlocked(manager, client, activity, BillingUserMessage.PRICE_CHANGED_REVIEW)
            runCurrent()
            assertEquals("base-token", manager.selectedOffer.value?.offerToken)
            manager.launchPurchaseFlow(activity, manager.selectedOffer.value)
            verify(exactly = 1) { client.launchBillingFlow(activity, any()) }
            manager.destroy()
        }

    @Test
    fun `overlapping price refreshes coalesce and destroy cancels the query`() =
        runTest {
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val client = mockk<BillingClient>(relaxed = true)
            val response = CompletableDeferred<ProductDetailsResult>()
            var cancelled = false
            coEvery { client.queryProductDetails(any()) } coAnswers {
                try {
                    response.await()
                } catch (failure: kotlinx.coroutines.CancellationException) {
                    cancelled = true
                    throw failure
                }
            }
            val manager = createManager(client)
            manager.retryProductDetails()
            manager.retryProductDetails()
            assertEquals(BillingProductStatus.Loading, manager.productStatus.value)
            coVerify(exactly = 1) { client.queryProductDetails(any()) }
            manager.destroy()
            runCurrent()
            assertTrue(cancelled)
            response.complete(productResult(launchProduct(1_000, 2_000)))
            runCurrent()
            assertNull(manager.selectedOffer.value)
        }

    @Test
    fun `destroy rejects a product query result even if the request completes`() =
        runTest {
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val client = mockk<BillingClient>(relaxed = true)
            val response = CompletableDeferred<ProductDetailsResult>()
            var returned = false
            coEvery { client.queryProductDetails(any()) } coAnswers {
                withContext(NonCancellable) {
                    response.await().also { returned = true }
                }
            }
            val manager = createManager(client)
            manager.retryProductDetails()
            manager.destroy()
            response.complete(productResult(launchProduct(1_000, 2_000)))
            runCurrent()
            assertTrue(returned)
            assertNull(manager.selectedOffer.value)
        }

    @Test
    fun `deadline invalidation clears the quote before a failed refresh`() =
        runTest {
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            val client = mockk<BillingClient>(relaxed = true)
            coEvery { client.queryProductDetails(any()) } returns
                ProductDetailsResult(billingResult(BillingClient.BillingResponseCode.NETWORK_ERROR), emptyList())
            val manager = createManager(client)
            val now = System.currentTimeMillis()
            manager.applyProductDetailsResult(productResult(launchProduct(now - 10_000, now + 10_000)))
            assertEquals("launch-token", manager.selectedOffer.value?.offerToken)
            advanceTimeBy(10_001)
            runCurrent()
            assertNull(manager.selectedOffer.value)
            assertTrue(manager.productStatus.value is BillingProductStatus.Unavailable)
            manager.destroy()
        }

    private fun productResult(product: ProductDetails) =
        ProductDetailsResult(billingResult(BillingClient.BillingResponseCode.OK), listOf(product))
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillingManagerRestoreTest : BillingManagerTestFixture() {
    @Test
    fun `restore waits for initial billing connection before querying purchases`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            every { billingClient.isReady } returns false
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returns
                PurchasesResult(
                    billingResult(BillingClient.BillingResponseCode.OK),
                    listOf(proPurchase()),
                )
            val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))
            val clientField = BillingManager::class.java.getDeclaredField("billingClient")
            clientField.isAccessible = true
            clientField.set(manager, billingClient)

            val restore = async { manager.restorePurchasesWithResult() }
            runCurrent()
            assertFalse(restore.isCompleted)
            coVerify(exactly = 0) { billingClient.queryPurchasesAsync(any()) }

            val readyField = BillingManager::class.java.getDeclaredField("initialConnectionReady")
            readyField.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            (readyField.get(manager) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = true

            assertEquals(RestorePurchasesResult.RESTORED, restore.await())
            coVerify(exactly = 1) { billingClient.queryPurchasesAsync(any()) }
        }

    @Test
    fun `cancelled purchase leaves pro unpurchased`() {
        val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))

        manager.onPurchasesUpdated(
            billingResult(BillingClient.BillingResponseCode.USER_CANCELED),
            null,
        )

        assertFalse(manager.isProPurchased.value)
    }

    @Test
    fun `cancelled purchase emits cancellation message`() =
        runTest {
            val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))
            val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.USER_CANCELED),
                null,
            )

            assertEquals(BillingUserMessage.PURCHASE_CANCELLED, message.await())
        }

    @Test
    fun `network purchase failure emits network message`() =
        runTest {
            val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))
            val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.NETWORK_ERROR),
                null,
            )

            assertEquals(BillingUserMessage.PURCHASE_NETWORK_ERROR, message.await())
        }

    @Test
    fun `already owned response restores pro from purchase query`() =
        runTest {
            val billingClient = clientWithProPurchase()
            val manager = createManager(billingClient)

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED),
                null,
            )
            advanceUntilIdle()

            assertTrue(manager.isProPurchased.value)
            coVerify { billingClient.queryPurchasesAsync(any()) }
        }

    @Test
    fun `already owned response emits restore failed message when purchase query finds nothing`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returns
                PurchasesResult(
                    billingResult(BillingClient.BillingResponseCode.OK),
                    emptyList(),
                )
            val manager = createManager(billingClient)
            val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

            manager.onPurchasesUpdated(
                billingResult(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED),
                null,
            )
            advanceUntilIdle()

            assertFalse(manager.isProPurchased.value)
            assertEquals(BillingUserMessage.ALREADY_OWNED_RESTORE_FAILED, message.await())
        }

    @Test
    fun `purchase flow result emits returned network failure`() =
        runTest {
            val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))
            val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

            manager.applyPurchaseFlowResult(
                billingResult(BillingClient.BillingResponseCode.NETWORK_ERROR),
            )

            assertEquals(BillingUserMessage.PURCHASE_NETWORK_ERROR, message.await())
        }

    @Test
    fun `already owned launch result restores purchased entitlement`() =
        runTest {
            val billingClient = clientWithProPurchase()
            every { billingClient.acknowledgePurchase(any(), any()) } answers {
                secondArg<AcknowledgePurchaseResponseListener>()
                    .onAcknowledgePurchaseResponse(billingResult(BillingClient.BillingResponseCode.OK))
            }
            val manager = createManager(billingClient)

            manager.applyPurchaseFlowResult(billingResult(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED))
            advanceUntilIdle()

            assertTrue(manager.isProPurchased.value)
            assertTrue(manager.purchaseStateReady.value)
            assertFalse(manager.purchaseFlowInFlight.value)
            coVerify(exactly = 1) { billingClient.queryPurchasesAsync(any()) }
            verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
            manager.destroy()
        }

    @Test
    fun `already owned launch result reports empty or failed restore`() =
        runTest {
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            listOf(
                BillingClient.BillingResponseCode.OK,
                BillingClient.BillingResponseCode.NETWORK_ERROR,
            ).forEach { code ->
                val billingClient = mockk<BillingClient>(relaxed = true)
                coEvery { billingClient.queryPurchasesAsync(any()) } returns
                    PurchasesResult(billingResult(code), emptyList())
                val manager = createManager(billingClient)
                val message = async(UnconfinedTestDispatcher(testScheduler)) { manager.purchaseMessages.first() }

                manager.applyPurchaseFlowResult(billingResult(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED))
                advanceUntilIdle()

                assertFalse(manager.isProPurchased.value)
                assertEquals(BillingUserMessage.ALREADY_OWNED_RESTORE_FAILED, message.await())
                val queries = if (code == BillingClient.BillingResponseCode.OK) 2 else 1
                coVerify(exactly = queries) { billingClient.queryPurchasesAsync(any()) }
                manager.destroy()
            }
        }

    @Test
    fun `empty product details marks product unavailable`() {
        val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))

        manager.applyProductDetailsResult(
            ProductDetailsResult(
                billingResult(BillingClient.BillingResponseCode.OK),
                emptyList(),
            ),
        )

        assertEquals(
            BillingProductStatus.Unavailable(BillingUserMessage.PURCHASE_UNAVAILABLE),
            manager.productStatus.value,
        )
    }

    @Test
    fun `only the one time Pro product can supply the purchase quote`() {
        val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))
        val unrelated = launchProduct(1_000L, 2_000L)
        every { unrelated.productId } returns "unrelated"
        val subscription = launchProduct(1_000L, 2_000L)
        every { subscription.productType } returns BillingClient.ProductType.SUBS
        val ok = billingResult(BillingClient.BillingResponseCode.OK)

        manager.applyProductDetailsResult(ProductDetailsResult(ok, listOf(unrelated, subscription)))
        assertNull(manager.selectedOffer.value)
        assertEquals(
            BillingProductStatus.Unavailable(BillingUserMessage.PURCHASE_UNAVAILABLE),
            manager.productStatus.value,
        )

        val pro = launchProduct(1_000L, 2_000L)
        manager.applyProductDetailsResult(ProductDetailsResult(ok, listOf(unrelated, subscription, pro)))
        assertEquals("base-token", manager.selectedOffer.value?.offerToken)
    }

    @Test
    fun `network product details failure marks product network error`() {
        val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))

        manager.applyProductDetailsResult(
            ProductDetailsResult(
                billingResult(BillingClient.BillingResponseCode.NETWORK_ERROR),
                emptyList(),
            ),
        )

        assertEquals(
            BillingProductStatus.Unavailable(BillingUserMessage.PURCHASE_NETWORK_ERROR),
            manager.productStatus.value,
        )
    }

    @Test
    fun `restore result distinguishes query failure from missing purchases`() =
        runTest {
            val billingClient = mockk<BillingClient>(relaxed = true)
            mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
            coEvery { billingClient.queryPurchasesAsync(any()) } returns
                PurchasesResult(
                    billingResult(BillingClient.BillingResponseCode.ERROR),
                    emptyList(),
                )
            val manager = createManager(billingClient)

            val result = manager.restorePurchasesWithResult()

            assertEquals(RestorePurchasesResult.FAILED, result)
        }

    @Test
    fun `developer error leaves pro unpurchased`() {
        val manager = BillingManager(context, CoroutineScope(Dispatchers.Main.immediate))

        manager.onPurchasesUpdated(
            billingResult(BillingClient.BillingResponseCode.DEVELOPER_ERROR),
            null,
        )

        assertFalse(manager.isProPurchased.value)
    }

    private fun clientWithProPurchase(): BillingClient {
        val billingClient = mockk<BillingClient>(relaxed = true)
        mockkStatic("com.android.billingclient.api.BillingClientKotlinKt")
        coEvery { billingClient.queryPurchasesAsync(any()) } returns
            PurchasesResult(
                billingResult(BillingClient.BillingResponseCode.OK),
                listOf(proPurchase()),
            )
        return billingClient
    }
}
