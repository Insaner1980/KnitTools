package com.finnvek.knittools.pro

import com.finnvek.knittools.billing.BillingManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProManagerTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    private fun inactiveDemo(): ProDemoAccess = mockk { every { active } returns MutableStateFlow(false) }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(ProPolicyTestControl)
        every { ProPolicyTestControl.isActive } returns true
    }

    @After
    fun tearDown() {
        unmockkObject(ProPolicyTestControl)
        Dispatchers.resetMain()
    }

    @Test
    fun `without a demo only confirmed Play ownership grants access after the trial`() =
        runTest {
            val ready = MutableStateFlow(false)
            val trial =
                mockk<TrialManager>(relaxed = true) {
                    every { trialState } returns MutableStateFlow(TrialState(hasStarted = true))
                }
            val purchased = MutableStateFlow(false)
            val billing =
                mockk<BillingManager> {
                    every { isProPurchased } returns purchased
                    every { purchaseStateReady } returns ready
                    every { purchaseQueryFailed } returns MutableStateFlow(false)
                }
            val manager = ProManager(trial, billing, inactiveDemo())
            manager.initialize()
            assertFalse(manager.isPro())
            assertFalse(manager.initialStateReady.value)
            ready.value = true
            assertEquals(ProStatus.TRIAL_EXPIRED, manager.proState.value.status)
            assertFalse(manager.hasCurrentFeature(ProFeature.WIDGET))
            purchased.value = true
            assertEquals(ProStatus.PRO_PURCHASED, manager.proState.value.status)
            assertTrue(ProFeature.entries.all { manager.hasFeatureAfterInitialLoad(it) })
            assertTrue(manager.hasCurrentFeature(ProFeature.UNLIMITED_YARN))
            purchased.value = false
            assertEquals(ProStatus.TRIAL_EXPIRED, manager.proState.value.status)
            assertFalse(manager.hasFeature(ProFeature.WIDGET))
        }

    @Test
    fun `demo opens every feature with an expired trial and unavailable billing and can be exited`() =
        runTest {
            val demoEnabled = MutableStateFlow(false)
            val recordedTrial = MutableStateFlow(TrialState(hasStarted = true))
            val trial =
                mockk<TrialManager>(relaxed = true) {
                    every { trialState } returns recordedTrial
                }
            val purchased = MutableStateFlow(false)
            val billing =
                mockk<BillingManager> {
                    every { isProPurchased } returns purchased
                    every { purchaseStateReady } returns MutableStateFlow(false)
                    every { purchaseQueryFailed } returns MutableStateFlow(true)
                }
            val manager = ProManager(trial, billing, mockk { every { active } returns demoEnabled })
            manager.initialize()
            demoEnabled.value = true
            assertEquals(ProStatus.DEMO, manager.proState.value.status)
            assertTrue(ProFeature.entries.all { manager.hasFeatureAfterInitialLoad(it) })
            assertFalse(purchased.value)
            purchased.value = true
            assertEquals(ProStatus.PRO_PURCHASED, manager.proState.value.status)
            val startedAt = currentTime
            assertTrue(manager.hasFeatureAfterInitialLoad(ProFeature.WIDGET))
            assertEquals(startedAt, currentTime)
            every { ProPolicyTestControl.currentPurchased(true) } returns false
            assertTrue(manager.hasCurrentFeature(ProFeature.UNLIMITED_YARN))
            purchased.value = false
            demoEnabled.value = false
            assertEquals(ProStatus.TRIAL_EXPIRED, manager.proState.value.status)
            assertFalse(manager.hasFeature(ProFeature.WIDGET))
            recordedTrial.value =
                TrialState(hasStarted = true, isActive = true, daysRemaining = 6, startTimestamp = 42L)
            val beforeDemo = manager.proState.value
            assertEquals(ProStatus.TRIAL_ACTIVE, beforeDemo.status)
            demoEnabled.value = true
            assertEquals(ProStatus.DEMO, manager.proState.value.status)
            demoEnabled.value = false
            assertEquals(beforeDemo, manager.proState.value)
            coVerify(exactly = 0) { trial.startTrial() }
        }

    @Test
    fun `initial controls wait for trial and purchase resolution including terminal query failure`() =
        kotlinx.coroutines.test.runTest {
            val initialized = kotlinx.coroutines.CompletableDeferred<Unit>()
            val trial =
                mockk<TrialManager> {
                    coEvery { initialize() } coAnswers { initialized.await() }
                    every { trialState } returns MutableStateFlow(TrialState())
                }
            val ready = MutableStateFlow(false)
            val failed = MutableStateFlow(false)
            val billing =
                mockk<BillingManager> {
                    every { isProPurchased } returns MutableStateFlow(false)
                    every { purchaseStateReady } returns ready
                    every { purchaseQueryFailed } returns failed
                }
            val manager =
                ProManager(
                    trial,
                    billing,
                    inactiveDemo(),
                )
            manager.initialize()
            assertFalse(manager.initialControlsReady.value)
            initialized.complete(Unit)
            assertFalse(manager.initialControlsReady.value)
            assertEquals(ProActionAccess.Unknown, manager.featureAccessFlow(ProFeature.WIDGET).first())
            failed.value = true
            assertTrue(manager.initialControlsReady.value)
            assertFalse(manager.initialStateReady.value)
            assertEquals(ProStatus.TRIAL_NOT_STARTED, manager.proState.value.status)
            assertEquals(ProActionAccess.Unknown, manager.featureAccessFlow(ProFeature.WIDGET).first())
            ready.value = true
            assertTrue(manager.initialControlsReady.value)
            assertTrue(manager.initialStateReady.value)
            assertEquals(ProActionAccess.Locked, manager.featureAccessFlow(ProFeature.WIDGET).first())
            every { ProPolicyTestControl.isActive } returns false
            assertEquals(ProActionAccess.Allowed, manager.featureAccessFlow(ProFeature.WIDGET).first())
            assertFalse(manager.isPro())
        }

    @Test
    fun `unresolved entitlement waits one timeout budget`() =
        runTest {
            val trial =
                mockk<TrialManager>(relaxed = true) {
                    every { trialState } returns MutableStateFlow(TrialState())
                }
            val billing =
                mockk<BillingManager> {
                    every { isProPurchased } returns MutableStateFlow(false)
                    every { purchaseStateReady } returns MutableStateFlow(false)
                    every { purchaseQueryFailed } returns MutableStateFlow(true)
                }
            val manager =
                ProManager(
                    trial,
                    billing,
                    inactiveDemo(),
                )
            manager.initialize()
            val startedAt = currentTime

            assertEquals(ProActionAccess.Unknown, manager.featureAccessAfterInitialLoad(ProFeature.WIDGET))
            assertEquals(2_000L, currentTime - startedAt)
        }

    @Test
    fun `initialize allows retry when trial initialization fails`() {
        val failure = IllegalStateException("trial state unavailable")
        val trialManager =
            mockk<TrialManager> {
                coEvery { initialize() } throws failure
            }
        val billingManager = mockk<BillingManager>(relaxed = true)
        val manager =
            ProManager(
                trialManager,
                billingManager,
                inactiveDemo(),
            )

        manager.initialize()

        manager.initialize()

        coVerify(exactly = 2) { trialManager.initialize() }
    }

    @Test
    fun `startTrial delegates the explicit user action`() =
        kotlinx.coroutines.test.runTest {
            val trialManager = mockk<TrialManager>()
            coEvery { trialManager.startTrial() } returns TrialStartResult.Started
            val manager =
                ProManager(
                    trialManager,
                    mockk(relaxed = true),
                    inactiveDemo(),
                )

            val result = manager.startTrial()

            assertEquals(TrialStartResult.Started, result)
            coVerify(exactly = 1) { trialManager.startTrial() }

            coEvery { trialManager.startTrial() } throws IllegalStateException("DataStore unavailable")
            assertEquals(TrialStartResult.Failed, manager.startTrial())

            val cancellation = CancellationException("cancelled")
            coEvery { trialManager.startTrial() } throws cancellation
            assertEquals(cancellation, runCatching { manager.startTrial() }.exceptionOrNull())
        }

    @Test
    fun `verified purchase stays purchased when trial is expired or tampered`() {
        val trialStates = MutableStateFlow(TrialState(hasStarted = true))
        val trialManager =
            mockk<TrialManager> {
                coEvery { initialize() } returns Unit
                every { trialState } returns trialStates
            }
        val billingManager =
            mockk<BillingManager> {
                every { isProPurchased } returns MutableStateFlow(true)
                every { purchaseStateReady } returns MutableStateFlow(true)
                every { purchaseQueryFailed } returns MutableStateFlow(false)
            }
        val manager =
            ProManager(
                trialManager,
                billingManager,
                inactiveDemo(),
            )

        manager.initialize()
        assertEquals(ProStatus.PRO_PURCHASED, manager.proState.value.status)

        trialStates.value = TrialState(hasStarted = true, clockTampered = true)
        assertEquals(ProStatus.PRO_PURCHASED, manager.proState.value.status)
    }
}
