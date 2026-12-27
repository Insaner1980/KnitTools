package com.finnvek.knittools.pro

import com.finnvek.knittools.billing.BillingManager
import com.finnvek.knittools.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProManager
    @Inject
    constructor(
        private val trialManager: TrialManager,
        private val billingManager: BillingManager,
        private val demoAccess: ProDemoAccess,
        @param:ApplicationScope private val scope: CoroutineScope =
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    ) {
        private val _proState = MutableStateFlow(ProState())
        val proState: StateFlow<ProState> = _proState.asStateFlow()
        private val _initialStateReady = MutableStateFlow(false)
        val initialStateReady: StateFlow<Boolean> = _initialStateReady.asStateFlow()
        private val _initialControlsReady = MutableStateFlow(false)
        val initialControlsReady: StateFlow<Boolean> = _initialControlsReady.asStateFlow()

        @Volatile
        private var currentDemoActive = false

        private var initialized = false

        @Suppress("TooGenericExceptionCaught")
        fun initialize() {
            if (initialized) return
            initialized = true
            _initialStateReady.value = false
            _initialControlsReady.value = false
            scope.launch {
                try {
                    trialManager.initialize()

                    // Debugin policy-testipaketti voi ohjata tiloja; releasessa ne kulkevat sellaisenaan.
                    combine(
                        ProPolicyTestControl.trialState(trialManager.trialState),
                        ProPolicyTestControl.purchased(billingManager.isProPurchased),
                        ProPolicyTestControl.purchaseStateReady(billingManager.purchaseStateReady),
                        billingManager.purchaseQueryFailed,
                        demoAccess.active.onEach { currentDemoActive = it },
                    ) { trial, isPurchased, purchaseStateReady, purchaseQueryFailed, demoActive ->
                        val state = resolveProState(trial, isPurchased, demoActive)
                        val entitlementAvailable = trial.isAvailable || isPurchased
                        Triple(
                            state,
                            demoActive || (entitlementAvailable && purchaseStateReady),
                            demoActive || (entitlementAvailable && (purchaseStateReady || purchaseQueryFailed)),
                        )
                    }.collect { (state, purchaseStateReady, controlsReady) ->
                        _proState.value = state
                        _initialStateReady.value = purchaseStateReady
                        _initialControlsReady.value = controlsReady
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _initialStateReady.value = false
                    _initialControlsReady.value = false
                    initialized = false
                }
            }
        }

        private fun resolveProState(
            trial: TrialState,
            isPurchased: Boolean,
            demoActive: Boolean,
        ): ProState =
            when {
                isPurchased -> {
                    ProState(
                        status = ProStatus.PRO_PURCHASED,
                        trialDaysRemaining = 0,
                        trialStartTimestamp = trial.startTimestamp,
                    )
                }

                demoActive -> {
                    ProState(status = ProStatus.DEMO)
                }

                trial.isActive -> {
                    ProState(
                        status = ProStatus.TRIAL_ACTIVE,
                        trialDaysRemaining = trial.daysRemaining,
                        trialStartTimestamp = trial.startTimestamp,
                    )
                }

                !trial.hasStarted -> {
                    ProState(status = ProStatus.TRIAL_NOT_STARTED)
                }

                else -> {
                    ProState(
                        status = ProStatus.TRIAL_EXPIRED,
                        trialDaysRemaining = 0,
                        trialStartTimestamp = trial.startTimestamp,
                    )
                }
            }

        fun hasFeature(feature: ProFeature): Boolean = _proState.value.hasFeature(feature)

        internal fun hasCurrentFeature(feature: ProFeature): Boolean = currentProState().hasFeature(feature)

        private fun currentProState(trial: TrialState = trialManager.trialState.value): ProState =
            resolveProState(
                ProPolicyTestControl.currentTrialState(trial),
                ProPolicyTestControl.currentPurchased(billingManager.isProPurchased.value),
                currentDemoActive,
            )

        suspend fun startTrial(): TrialStartResult =
            try {
                ProPolicyTestControl.startTrial { trialManager.startTrial() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TrialStartResult.Failed
            }

        suspend fun hasFeatureAfterInitialLoad(feature: ProFeature): Boolean =
            when (featureAccessAfterInitialLoad(feature)) {
                ProActionAccess.Allowed, ProActionAccess.Trial -> true
                ProActionAccess.Locked, ProActionAccess.Unknown -> false
            }

        suspend fun featureAccessAfterInitialLoad(feature: ProFeature): ProActionAccess {
            withTimeoutOrNull(INITIAL_STATE_WAIT_TIMEOUT_MS) {
                initialStateReady.first { it }
                if (!currentDemoActive &&
                    !ProPolicyTestControl.currentPurchaseStateReady(billingManager.purchaseStateReady.value)
                ) {
                    ProPolicyTestControl.purchaseStateReady(billingManager.purchaseStateReady).first { it }
                }
            }
            val state =
                if (feature == ProFeature.WIDGET && trialManager.trialState.value.isActive) {
                    currentProState(trialManager.currentTrialState())
                } else {
                    currentProState()
                }
            return proActionAccess(
                state,
                ready = initialStateReady.value || state.hasFeature(feature),
                feature = feature,
            )
        }

        fun featureAccessFlow(feature: ProFeature): Flow<ProActionAccess> =
            combine(proState, initialStateReady) { state, ready ->
                proActionAccess(state, ready = ready || state.hasFeature(feature), feature = feature)
            }.distinctUntilChanged()

        fun hasFeatureFlow(feature: ProFeature): Flow<Boolean> =
            proState
                .map { it.hasFeature(feature) }
                .distinctUntilChanged()

        suspend fun activateDemo(code: String): Boolean = demoAccess.activate(code)

        suspend fun deactivateDemo(): Boolean = demoAccess.deactivate()

        fun isPro(): Boolean = _proState.value.isPro

        private companion object {
            private const val INITIAL_STATE_WAIT_TIMEOUT_MS = 2_000L
        }
    }
