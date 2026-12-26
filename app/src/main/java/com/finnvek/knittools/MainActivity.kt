package com.finnvek.knittools

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.finnvek.knittools.analytics.PostHogAnalytics
import com.finnvek.knittools.billing.BillingManager
import com.finnvek.knittools.billing.BillingProductStatus
import com.finnvek.knittools.billing.SelectedOneTimeOffer
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.data.local.RecoverableOpenHelper
import com.finnvek.knittools.data.storage.CounterLaunchTokenStore
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.parseWebPatternSharedText
import com.finnvek.knittools.pro.InAppReviewManager
import com.finnvek.knittools.pro.InAppUpdateManager
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.TrialManager
import com.finnvek.knittools.repository.TrialJourneyStateRepository
import com.finnvek.knittools.ui.LocalUsageAnalytics
import com.finnvek.knittools.ui.ProvidePreferenceAwareHapticFeedback
import com.finnvek.knittools.ui.SplashLogoDrawable
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.ProPriceDetails
import com.finnvek.knittools.ui.layout.LocalAdaptiveModalWindow
import com.finnvek.knittools.ui.layout.LocalWindowFolds
import com.finnvek.knittools.ui.layout.rememberWindowFolds
import com.finnvek.knittools.ui.navigation.CounterLaunchRequest
import com.finnvek.knittools.ui.navigation.IncomingPdfHost
import com.finnvek.knittools.ui.navigation.IncomingPdfViewModel
import com.finnvek.knittools.ui.navigation.KnitToolsNavActions
import com.finnvek.knittools.ui.navigation.KnitToolsNavHost
import com.finnvek.knittools.ui.navigation.KnitToolsNavRequests
import com.finnvek.knittools.ui.navigation.LocalEntryActionsBlocked
import com.finnvek.knittools.ui.navigation.PatternShareCoordinatorViewModel
import com.finnvek.knittools.ui.navigation.PatternShareOfferResult
import com.finnvek.knittools.ui.navigation.TopLevelDestination
import com.finnvek.knittools.ui.navigation.receiveFromIntent
import com.finnvek.knittools.ui.navigation.restoreInterruptedReceive
import com.finnvek.knittools.ui.navigation.toPatternSharePayload
import com.finnvek.knittools.ui.screens.backup.BackupScreen
import com.finnvek.knittools.ui.screens.pro.TrialJourneyCoordinator
import com.finnvek.knittools.ui.screens.pro.TrialJourneyPresentation
import com.finnvek.knittools.ui.screens.pro.toMessageRes
import com.finnvek.knittools.ui.screens.pro.trialSummaryText
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.actionTextButtonColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var inAppReviewManager: InAppReviewManager

    @Inject
    lateinit var inAppUpdateManager: InAppUpdateManager

    @Inject
    lateinit var billingManager: BillingManager

    @Inject
    lateinit var preferencesManager: PreferencesManager

    @Inject
    lateinit var proManager: ProManager

    @Inject
    lateinit var trialManager: TrialManager

    @Inject
    lateinit var trialJourneyStateRepository: TrialJourneyStateRepository

    @Inject
    lateinit var trialJourneyCoordinator: TrialJourneyCoordinator

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    private val patternShareCoordinator: PatternShareCoordinatorViewModel by viewModels(
        extrasProducer = {
            MutableCreationExtras(defaultViewModelCreationExtras).apply {
                this[DEFAULT_ARGS_KEY] = Bundle()
            }
        },
    )
    private val incomingPdfViewModel: IncomingPdfViewModel by viewModels(
        extrasProducer = {
            MutableCreationExtras(defaultViewModelCreationExtras).apply {
                this[DEFAULT_ARGS_KEY] = Bundle()
            }
        },
    )

    private val updateResultLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            inAppUpdateManager.onUpdateFlowResult(result.resultCode)
            // Flexible mode — lataustulos käsitellään installStateListenerissa
        }

    private val counterLaunchValidation: CounterLaunchValidation by viewModels()
    private var counterLaunchRequest by mutableStateOf<CounterLaunchRequest?>(null)
    private var consumedProAction: String? = null
    private var openProUpgradeRequest by mutableStateOf(false)
    private var openWidgetProPromptRequest by mutableStateOf(false)
    private var consumedCounterLaunchRequestId: String? = null
    private var reviewAttemptedThisResume = false
    private var consumedPatternShareIntent = false
    private var startupThemeLoaded = false
    private var startupSplashRemoved by mutableStateOf(false)
    private var splashExitAnimator: ValueAnimator? = null
    private var edgeToEdgeDarkTheme: Boolean? = null
    private var launchRequestJob: Job? = null
    private var launchRequestsReady by mutableStateOf(false)
    private var suppressPassiveTrialNotice by mutableStateOf(true)
    private var passiveTrialNoticeBlockedByNavigation by mutableStateOf(true)
    private var showTrialEndedNotice by mutableStateOf(false)
    private var showTrialThreeDayNotice by mutableStateOf(false)
    private var trialNoticeResumeGeneration by mutableLongStateOf(0L)
    private var trialNoticeResolved by mutableStateOf(false)
    private var completedNoticeGeneration = -1L
    internal val trialNoticeCheckComplete: Boolean
        get() = completedNoticeGeneration == trialNoticeResumeGeneration

    internal var startupSurfaceReady = false
        private set

    @Inject
    lateinit var analytics: PostHogAnalytics

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Android 12L can omit the exit callback. Samsung Android 14 can retain the transferred surface.
        val usePlatformSplashExit =
            Build.VERSION.SDK_INT == Build.VERSION_CODES.S_V2 ||
                (
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                        Build.MANUFACTURER.equals("samsung", ignoreCase = true)
                )
        // Saman prosessin uudelleenluonti ei saa uutta aloitusikkunaa; prosessin palautus odottaa oikeaa splashiä.
        startupSplashRemoved = lastNonConfigurationInstance != null || usePlatformSplashExit
        // AppCompat bypasses ComponentActivity's content-view draw listener. Render the ready frame
        // even when the final gate changes no pixels, so startup traces can pair it with this report.
        fullyDrawnReporter.addOnReportDrawnListener { window.decorView.invalidate() }
        showTrialEndedNotice = savedInstanceState?.getBoolean(STATE_TRIAL_ENDED_NOTICE_PENDING) == true
        showTrialThreeDayNotice = savedInstanceState?.getBoolean(STATE_TRIAL_THREE_DAY_NOTICE_PENDING) == true
        if (savedInstanceState?.getBoolean(STATE_TRIAL_JOURNEY_PENDING) == true) {
            trialJourneyCoordinator.requestStartedJourney(
                fromOnboarding = savedInstanceState.getBoolean(STATE_TRIAL_JOURNEY_ONBOARDING),
            )
        }
        suppressPassiveTrialNotice = savedInstanceState?.getBoolean(STATE_SUPPRESS_PASSIVE_TRIAL_NOTICE) == true
        // A locale change can recreate the Activity before it draws its first frame.
        splashScreen.setKeepOnScreenCondition { !startupThemeLoaded && !isDestroyed }
        if (!usePlatformSplashExit) {
            splashScreen.setOnExitAnimationListener(::animateSplashExit)
        }
        (application as App).onIncomingPdfStateRestored(incomingPdfViewModel.pending.value?.localUri)
        startLaunchRequestInitialization(savedInstanceState)
        checkForInAppUpdate()
        setContent {
            StartupContent(
                checkDatabaseRecovery = { retry ->
                    checkStartupDatabase(ioDispatcher, retry) { (application as App).database.get().openHelper }
                },
                recoveryDarkTheme = {
                    val prefs by preferencesManager.preferences.collectAsStateWithLifecycle(initialValue = null)
                    prefs.resolveStartupDarkTheme(isSystemInDarkTheme())
                },
                onRecoveryThemeReady = { dark ->
                    applyEdgeToEdgeIfNeeded(dark)
                    startupThemeLoaded = true
                },
                onBack = ::finish,
                onRestored = { startActivity(Intent.makeRestartActivityTask(componentName)) },
            ) {
                MainActivityContent()
            }
        }
    }

    private fun animateSplashExit(splash: SplashScreenViewProvider) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            splash.remove()
            startupSplashRemoved = true
            return
        }

        val logo = SplashLogoDrawable(BitmapFactory.decodeResource(resources, R.drawable.splash_logo))
        val animator =
            createSplashExitAnimator(splash, logo) {
                startupSplashRemoved = true
                splashExitAnimator = null
            }
        splashExitAnimator = animator
        animator.start()
    }

    @Composable
    @Suppress("kotlin:S3776") // Aktivointipyynnöt käsitellään yhdessä activityn juurisisällössä.
    private fun MainActivityContent() {
        val languageApplied by preferencesManager.storedAppLanguageApplied.collectAsStateWithLifecycle()
        val languageFallback by preferencesManager.startupLanguageFallback.collectAsStateWithLifecycle()
        val languageReady = languageApplied || languageFallback
        val prefs by preferencesManager.preferences.collectAsStateWithLifecycle(initialValue = null)
        val proState by proManager.proState.collectAsStateWithLifecycle()
        val proStateReady by proManager.initialStateReady.collectAsStateWithLifecycle()
        val controlsReady by proManager.initialControlsReady.collectAsStateWithLifecycle()
        val trialFacts by trialJourneyStateRepository.state.collectAsStateWithLifecycle()
        val currentTrialFacts = trialFacts?.takeIf { it.trialStartTimestamp == proState.trialStartTimestamp }
        val trialJourneyPending by trialJourneyCoordinator.pending.collectAsStateWithLifecycle()
        val trialJourneyFromOnboarding by trialJourneyCoordinator.fromOnboarding.collectAsStateWithLifecycle()
        val lifecycleState by lifecycle.currentStateFlow.collectAsState()
        val patternShareImportRequest by patternShareCoordinator.pending.collectAsStateWithLifecycle()
        val incomingPdf by incomingPdfViewModel.pending.collectAsStateWithLifecycle()
        val receivingPdf by incomingPdfViewModel.receiving.collectAsStateWithLifecycle()
        val pdfBusy by incomingPdfViewModel.busy.collectAsStateWithLifecycle()
        val purchaseFlowInFlight by billingManager.purchaseFlowInFlight.collectAsStateWithLifecycle()
        var noticePurchaseMessage by rememberSaveable { mutableStateOf<Int?>(null) }
        LaunchedEffect(billingManager) {
            billingManager.purchaseMessages.collect {
                if (showTrialEndedNotice) noticePurchaseMessage = it.toMessageRes()
            }
        }
        val selectedOffer by billingManager.selectedOffer.collectAsStateWithLifecycle()
        val productStatus by billingManager.productStatus.collectAsStateWithLifecycle()
        var destinationReady by remember { mutableStateOf(false) }
        var onboardingVisible by remember { mutableStateOf(true) }
        var pdfSurfaceReady by remember { mutableStateOf(false) }
        val surfaceReady = if (incomingPdf != null) pdfSurfaceReady else destinationReady
        val startupReady =
            languageReady &&
                prefs != null &&
                launchRequestsReady &&
                startupSplashRemoved &&
                trialNoticeResolved &&
                counterLaunchRequest == null &&
                !openProUpgradeRequest &&
                !openWidgetProPromptRequest &&
                (patternShareImportRequest == null || incomingPdf != null) &&
                !receivingPdf &&
                surfaceReady
        // Register before either asynchronous language/theme early return. This does not hold the splash.
        val currentStartupReady by rememberUpdatedState(startupReady)
        ReportDrawnWhen { currentStartupReady }
        if (!languageReady) return
        val isDarkTheme = prefs.resolveStartupDarkTheme(isSystemInDarkTheme()) ?: return

        SideEffect {
            startupSurfaceReady = surfaceReady
            applyEdgeToEdgeIfNeeded(isDarkTheme)
            startupThemeLoaded = true
        }

        val reviewEligible by
            inAppReviewManager.reviewEligibility.collectAsStateWithLifecycle(initialValue = false)
        InAppReviewRequestEffect(reviewEligible && lifecycleState == Lifecycle.State.RESUMED) {
            if (!reviewAttemptedThisResume && lifecycle.currentState == Lifecycle.State.RESUMED) {
                reviewAttemptedThisResume = true
                inAppReviewManager.maybeRequestReview(this@MainActivity)
            }
        }

        val snackbarHostState = remember { SnackbarHostState() }
        // In-App Update: näytä snackbar aina kun ladattu päivitys havaitaan.
        val downloadedUpdatePromptId by
            inAppUpdateManager.downloadedUpdatePromptId.collectAsStateWithLifecycle()
        DownloadedUpdatePromptEffect(downloadedUpdatePromptId, snackbarHostState, inAppUpdateManager::completeUpdate)

        val entryActionsBlocked =
            listOf(
                onboardingVisible,
                !launchRequestsReady,
                !startupSplashRemoved,
                !trialNoticeResolved,
                !controlsReady,
                incomingPdf != null,
                receivingPdf,
                pdfBusy,
                purchaseFlowInFlight,
                showTrialEndedNotice,
                showTrialThreeDayNotice,
                patternShareImportRequest != null,
                snackbarHostState.currentSnackbarData != null,
            ).any { it }

        ProvidePreferenceAwareHapticFeedback(enabled = prefs?.hapticFeedback == true) {
            CompositionLocalProvider(
                LocalAdaptiveModalWindow provides true,
                LocalWindowFolds provides rememberWindowFolds(),
                LocalUsageAnalytics provides analytics,
                LocalEntryActionsBlocked provides entryActionsBlocked,
            ) {
                KnitToolsTheme(isDarkTheme = isDarkTheme) {
                    val noticeDataReady = proStateReady && currentTrialFacts != null
                    val noticeSurfaceReady =
                        listOf(
                            !onboardingVisible,
                            launchRequestsReady,
                            startupSplashRemoved,
                            destinationReady,
                            !suppressPassiveTrialNotice,
                            !passiveTrialNoticeBlockedByNavigation,
                            controlsReady,
                            incomingPdf == null,
                            !receivingPdf,
                            !pdfBusy,
                            !purchaseFlowInFlight,
                            patternShareImportRequest == null,
                            snackbarHostState.currentSnackbarData == null,
                            lifecycleState == Lifecycle.State.RESUMED,
                        ).all { it }
                    val noticeCanClaim =
                        noticeDataReady &&
                            noticeSurfaceReady &&
                            LocalWindowInfo.current.isWindowFocused &&
                            WindowInsets.ime.getBottom(LocalDensity.current) == 0
                    var checkedResumeGeneration by remember { mutableLongStateOf(-1L) }
                    LaunchedEffect(
                        noticeCanClaim,
                        noticeDataReady,
                        proState.status,
                        proState.trialDaysRemaining,
                        trialNoticeResumeGeneration,
                    ) {
                        if (noticeDataReady) {
                            if (proState.status != ProStatus.TRIAL_EXPIRED) showTrialEndedNotice = false
                            if (proState.status != ProStatus.TRIAL_ACTIVE || proState.trialDaysRemaining != 3) {
                                showTrialThreeDayNotice = false
                            }
                        }
                        if (noticeCanClaim && checkedResumeGeneration != trialNoticeResumeGeneration) {
                            // Tarkistus kuuluu käynnistykseen tai paluuseen, ei kesken käytön vaihtuvalle päivälle.
                            val generation = trialNoticeResumeGeneration
                            checkedResumeGeneration = generation
                            lifecycleScope.launch {
                                when (proState.status) {
                                    ProStatus.TRIAL_EXPIRED -> {
                                        if (!showTrialEndedNotice && trialManager.claimTrialEndNotice()) {
                                            showTrialEndedNotice = true
                                        }
                                    }

                                    ProStatus.TRIAL_ACTIVE -> {
                                        if (!showTrialThreeDayNotice && trialManager.claimTrialThreeDayNotice()) {
                                            showTrialThreeDayNotice = true
                                        }
                                    }

                                    else -> {
                                        Unit
                                    }
                                }
                                completedNoticeGeneration = maxOf(completedNoticeGeneration, generation)
                            }
                        }
                    }
                    LaunchedEffect(launchRequestsReady, suppressPassiveTrialNotice, controlsReady) {
                        if (launchRequestsReady && (suppressPassiveTrialNotice || controlsReady)) {
                            trialNoticeResolved = true
                        }
                    }
                    Surface(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .semantics { testTagsAsResourceId = true }
                                .testTag(if (startupReady) "startup_ready" else "startup_loading"),
                    ) {
                        KnitToolsNavHost(
                            launchRequestsReady = launchRequestsReady,
                            externalEntryActive = incomingPdf != null || receivingPdf,
                            onOnboardingVisible = { onboardingVisible = it },
                            onStartupReady = { destinationReady = it },
                            onPassiveTrialNoticeBlocked = { passiveTrialNoticeBlockedByNavigation = it },
                            startupGatesReady = controlsReady,
                            onScreenViewed = analytics::screenViewed,
                            startDestination = TopLevelDestination.Projects.route,
                            requests =
                                KnitToolsNavRequests(
                                    counterLaunch = counterLaunchRequest,
                                    openProUpgrade = openProUpgradeRequest,
                                    openWidgetProPrompt = openWidgetProPromptRequest,
                                    patternShareImport = patternShareImportRequest,
                                ),
                            snackbarHostState = snackbarHostState,
                            actions = createNavActions(),
                            trialJourney =
                                TrialJourneyPresentation(
                                    status = proState.status,
                                    ready = proStateReady,
                                    facts = currentTrialFacts,
                                    pending = trialJourneyPending,
                                    fromOnboarding = trialJourneyFromOnboarding,
                                ),
                            incomingPdfHost = { onNavigate ->
                                IncomingPdfHost(
                                    viewModelProvider = { incomingPdfViewModel },
                                    onNavigate = onNavigate,
                                    onStartupReady = { pdfSurfaceReady = it },
                                )
                            },
                        )
                    }
                    val trialEnded = showTrialEndedNotice && proState.status == ProStatus.TRIAL_EXPIRED
                    val trialEndingSoon =
                        showTrialThreeDayNotice &&
                            proState.status == ProStatus.TRIAL_ACTIVE &&
                            proState.trialDaysRemaining == 3
                    if ((trialEnded || trialEndingSoon) && noticeDataReady && noticeSurfaceReady) {
                        if (trialEnded) {
                            LifecycleResumeEffect(billingManager) {
                                billingManager.onPriceViewResumed()
                                onPauseOrDispose { }
                            }
                        }
                        TrialEndedDialog(
                            endingSoon = trialEndingSoon,
                            summary = trialSummaryText(currentTrialFacts, afterTrial = trialEnded),
                            offer = selectedOffer,
                            productStatus = productStatus,
                            purchaseInFlight = purchaseFlowInFlight,
                            onRetry = billingManager::retryProductDetails,
                            onPurchase = { displayedOffer ->
                                noticePurchaseMessage = null
                                billingManager.launchPurchaseFlow(this@MainActivity, displayedOffer)
                            },
                            purchaseMessage = noticePurchaseMessage,
                            onSeePro = {
                                noticePurchaseMessage = null
                                showTrialEndedNotice = false
                                showTrialThreeDayNotice = false
                                openProUpgradeRequest = true
                            },
                            onContinueFree = {
                                noticePurchaseMessage = null
                                showTrialEndedNotice = false
                                showTrialThreeDayNotice = false
                            },
                        )
                    }
                }
            }
        }
    }

    private fun createNavActions() =
        KnitToolsNavActions(
            onPurchasePro = billingManager::launchPurchaseFlow,
            onWebPdfDownload = incomingPdfViewModel::receiveDownload,
            onCounterLaunchHandled = { requestId ->
                if (counterLaunchRequest?.requestId == requestId) {
                    consumedCounterLaunchRequestId = requestId
                    counterLaunchRequest = null
                    counterLaunchValidation.clear()
                    intent.clearCounterLaunchIntent()
                }
            },
            isCurrentExternalCounterLaunch = { requestId -> counterLaunchRequest?.requestId == requestId },
            onProUpgradeLaunchHandled = {
                openProUpgradeRequest = false
                consumeProAction(ACTION_OPEN_PRO_UPGRADE)
            },
            onWidgetProPromptLaunchHandled = {
                openWidgetProPromptRequest = false
                consumeProAction(ACTION_OPEN_WIDGET_PRO_PROMPT)
            },
            onPatternShareImportHandled = patternShareCoordinator::acknowledge,
            onTrialJourneyHandled = trialJourneyCoordinator::consume,
        )

    private fun consumeProAction(action: String) {
        if (intent?.action != action) return
        consumedProAction = action
        intent?.action = Intent.ACTION_MAIN
    }

    private fun startLaunchRequestInitialization(savedInstanceState: Bundle?) {
        launchRequestJob?.cancel()
        launchRequestJob =
            lifecycleScope.launch {
                initializeLaunchRequests(savedInstanceState)
            }
    }

    private suspend fun initializeLaunchRequests(savedInstanceState: Bundle?) {
        launchRequestsReady = false
        consumedProAction = savedInstanceState?.getString(STATE_CONSUMED_PRO_ACTION)
        consumedPatternShareIntent = savedInstanceState?.getBoolean(STATE_PATTERN_SHARE_INTENT_CONSUMED) == true
        if (consumedPatternShareIntent) clearPatternShareIntent()
        incomingPdfViewModel.pdfIntentConsumed =
            incomingPdfViewModel.pdfIntentConsumed ||
            savedInstanceState?.getBoolean(STATE_PDF_INTENT_CONSUMED) == true
        restoreCounterLaunchRequest(savedInstanceState)
        if (intent?.action != consumedProAction) {
            openProUpgradeRequest = intent?.action == ACTION_OPEN_PRO_UPGRADE
            openWidgetProPromptRequest = intent?.action == ACTION_OPEN_WIDGET_PRO_PROMPT
        }
        val restoredPdf = incomingPdfViewModel.restoreInterruptedReceive(intent)
        val isTextShare = handlePatternShareIntentIfNeeded(intent)
        val isShareImport =
            restoredPdf ||
                isTextShare ||
                incomingPdfViewModel.receiveFromIntent(intent, contentResolver, ioDispatcher)
        if (isShareImport) {
            counterLaunchRequest = null
            counterLaunchValidation.clear()
        }
        suppressPassiveTrialNotice =
            savedInstanceState?.getBoolean(STATE_SUPPRESS_PASSIVE_TRIAL_NOTICE) == true ||
            openProUpgradeRequest ||
            openWidgetProPromptRequest ||
            isShareImport ||
            counterLaunchRequest != null
        launchRequestsReady = true
    }

    private fun checkForInAppUpdate() {
        inAppUpdateManager.checkForUpdate(
            resultLauncher = updateResultLauncher,
            canStartUpdateFlow = { !isFinishing && !isDestroyed },
        )
    }

    private suspend fun restoreCounterLaunchRequest(savedInstanceState: Bundle?) {
        consumedCounterLaunchRequestId = savedInstanceState?.getString(STATE_CONSUMED_COUNTER_LAUNCH_REQUEST_ID)
        counterLaunchValidation.activityAttempt = savedInstanceState?.getString(STATE_COUNTER_LAUNCH_ACTIVITY_ATTEMPT)
        counterLaunchRequest =
            savedInstanceState?.getString(STATE_PENDING_COUNTER_LAUNCH_REQUEST_ID)?.let { requestId ->
                CounterLaunchRequest(
                    requestId = requestId,
                    projectId = savedInstanceState.getLong(STATE_PENDING_COUNTER_LAUNCH_PROJECT_ID).takeIf { it > 0L },
                )
            } ?: counterLaunchValidation
                .requestFrom(
                    intent,
                    applicationContext,
                    ioDispatcher,
                    consumedCounterLaunchRequestId,
                ).await()
    }

    private fun applyEdgeToEdgeIfNeeded(isDarkTheme: Boolean) {
        if (edgeToEdgeDarkTheme == isDarkTheme) return
        edgeToEdgeDarkTheme = isDarkTheme
        applySystemBarStyle(isDarkTheme)
    }

    override fun onResume() {
        super.onResume()
        billingManager.refreshPurchasesOnResume()
        reviewAttemptedThisResume = false
        val launchingExternalDestination =
            !launchRequestsReady || counterLaunchRequest != null || openProUpgradeRequest || openWidgetProPromptRequest
        val handlingExternalImport =
            incomingPdfViewModel.pending.value != null || incomingPdfViewModel.receiving.value ||
                patternShareCoordinator.pending.value != null
        // A recreated activity must honor the suppression restored from its saved state.
        if (trialNoticeResumeGeneration > 0L &&
            !launchingExternalDestination && !handlingExternalImport && !passiveTrialNoticeBlockedByNavigation
        ) {
            suppressPassiveTrialNotice = false
        }
        trialNoticeResumeGeneration += 1L
        inAppUpdateManager.checkDownloadedOnResume()
        lifecycleScope.launch {
            preferencesManager.syncAppLanguageFromSystem()
        }
    }

    override fun onPause() {
        billingManager.onPurchaseHostPaused()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_TRIAL_ENDED_NOTICE_PENDING, showTrialEndedNotice)
        outState.putBoolean(STATE_TRIAL_THREE_DAY_NOTICE_PENDING, showTrialThreeDayNotice)
        outState.putBoolean(STATE_TRIAL_JOURNEY_PENDING, trialJourneyCoordinator.pending.value)
        outState.putBoolean(STATE_TRIAL_JOURNEY_ONBOARDING, trialJourneyCoordinator.fromOnboarding.value)
        outState.putBoolean(STATE_SUPPRESS_PASSIVE_TRIAL_NOTICE, suppressPassiveTrialNotice)
        outState.putString(STATE_CONSUMED_PRO_ACTION, consumedProAction)
        outState.putBoolean(STATE_PATTERN_SHARE_INTENT_CONSUMED, consumedPatternShareIntent)
        // Retry an interrupted copy after process restoration; retained ViewModels already suppress rotation replays.
        outState.putBoolean(
            STATE_PDF_INTENT_CONSUMED,
            incomingPdfViewModel.pdfIntentConsumed && !incomingPdfViewModel.receiving.value,
        )
        consumedCounterLaunchRequestId?.let {
            outState.putString(STATE_CONSUMED_COUNTER_LAUNCH_REQUEST_ID, it)
        }
        outState.putString(STATE_COUNTER_LAUNCH_ACTIVITY_ATTEMPT, counterLaunchValidation.activityAttempt)
        counterLaunchRequest?.let { request ->
            outState.putString(STATE_PENDING_COUNTER_LAUNCH_REQUEST_ID, request.requestId)
            request.projectId?.let { outState.putLong(STATE_PENDING_COUNTER_LAUNCH_PROJECT_ID, it) }
        }
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        splashExitAnimator?.cancel()
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        inAppUpdateManager.cleanup(finishing = isFinishing, launcher = updateResultLauncher)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        counterLaunchRequest = null
        counterLaunchValidation.clear()
        setIntent(intent)
        consumedProAction = null
        launchRequestsReady = false
        openProUpgradeRequest = intent.action == ACTION_OPEN_PRO_UPGRADE
        openWidgetProPromptRequest = intent.action == ACTION_OPEN_WIDGET_PRO_PROMPT
        launchRequestJob?.cancel()
        launchRequestJob =
            lifecycleScope.launch {
                val isShareImport =
                    handlePatternShareIntentIfNeeded(intent) ||
                        incomingPdfViewModel.receiveFromIntent(
                            intent,
                            contentResolver,
                            ioDispatcher,
                            isNewIntent = true,
                        )
                counterLaunchRequest =
                    if (isShareImport) {
                        counterLaunchValidation.clear()
                        null
                    } else {
                        counterLaunchValidation
                            .requestFrom(
                                intent,
                                applicationContext,
                                ioDispatcher,
                                consumedRequestId = null,
                            ).await()
                    }
                suppressPassiveTrialNotice =
                    openProUpgradeRequest ||
                    openWidgetProPromptRequest ||
                    isShareImport ||
                    counterLaunchRequest != null
                launchRequestsReady = true
            }
    }

    private fun handlePatternShareIntentIfNeeded(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        if (intent.type != MIME_TYPE_TEXT_PLAIN) return false

        val payload =
            try {
                parseWebPatternSharedText(
                    text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
                    subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                ).toPatternSharePayload()
            } catch (_: BadParcelableException) {
                return false
            }
        when (patternShareCoordinator.offer(payload)) {
            is PatternShareOfferResult.Accepted,
            is PatternShareOfferResult.Queued,
            -> {
                clearPatternShareIntent(intent)
            }

            PatternShareOfferResult.Busy -> {
                Toast.makeText(this, R.string.ravelry_import_could_not_import, Toast.LENGTH_SHORT).show()
                clearPatternShareIntent(intent)
            }
        }
        return true
    }

    private fun clearPatternShareIntent(sourceIntent: Intent? = intent) {
        sourceIntent
            ?.takeIf { it.action == Intent.ACTION_SEND && it.type == MIME_TYPE_TEXT_PLAIN }
            ?.apply {
                consumedPatternShareIntent = true
                setAction(Intent.ACTION_MAIN)
                setType(null)
                removeExtra(Intent.EXTRA_TEXT)
                removeExtra(Intent.EXTRA_SUBJECT)
            }
    }

    companion object {
        private const val STATE_CONSUMED_PRO_ACTION = "consumed_pro_action"
        private const val STATE_TRIAL_ENDED_NOTICE_PENDING = "trial_ended_notice_pending"
        private const val STATE_TRIAL_THREE_DAY_NOTICE_PENDING = "trial_three_day_notice_pending"
        private const val STATE_TRIAL_JOURNEY_PENDING = "trial_journey_pending"
        private const val STATE_TRIAL_JOURNEY_ONBOARDING = "trial_journey_onboarding"
        private const val STATE_SUPPRESS_PASSIVE_TRIAL_NOTICE = "suppress_passive_trial_notice"
        private const val STATE_PATTERN_SHARE_INTENT_CONSUMED = "pattern_share_intent_consumed"
        private const val STATE_PDF_INTENT_CONSUMED = "pdf_intent_consumed"
        private const val STATE_COUNTER_LAUNCH_ACTIVITY_ATTEMPT = "counter_launch_activity_attempt"
        private const val ACTION_OPEN_PRO_UPGRADE = "com.finnvek.knittools.action.OPEN_PRO_UPGRADE"
        private const val ACTION_OPEN_WIDGET_PRO_PROMPT = "com.finnvek.knittools.action.OPEN_WIDGET_PRO_PROMPT"
        private const val MIME_TYPE_TEXT_PLAIN = "text/plain"
        private const val STATE_CONSUMED_COUNTER_LAUNCH_REQUEST_ID =
            "com.finnvek.knittools.state.CONSUMED_COUNTER_LAUNCH_REQUEST_ID"
        private const val STATE_PENDING_COUNTER_LAUNCH_REQUEST_ID = "pending_counter_launch_request_id"
        private const val STATE_PENDING_COUNTER_LAUNCH_PROJECT_ID = "pending_counter_launch_project_id"

        fun createCounterLaunchIntent(
            context: Context,
            projectId: Long?,
        ): Intent =
            Intent(context, MainActivity::class.java).apply {
                CounterLaunchTokenStore.issueLaunchId(context)?.let { launchId ->
                    putExtra(EXTRA_OPEN_COUNTER, true)
                    projectId?.let { putExtra(EXTRA_PROJECT_ID, it) }
                    putExtra(EXTRA_COUNTER_LAUNCH_ID, launchId)
                }
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }

        fun createWidgetProPromptLaunchIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_WIDGET_PRO_PROMPT
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
    }
}

private fun AppCompatActivity.applySystemBarStyle(isDarkTheme: Boolean) {
    val transparent = Color.TRANSPARENT
    val systemBarStyle =
        SystemBarStyle.auto(
            lightScrim = transparent,
            darkScrim = transparent,
            detectDarkMode = { isDarkTheme },
        )
    enableEdgeToEdge(
        statusBarStyle = systemBarStyle,
        navigationBarStyle = systemBarStyle,
    )
}

private fun Intent?.clearCounterLaunchIntent() {
    this?.removeExtra(EXTRA_OPEN_COUNTER)
    this?.removeExtra(EXTRA_PROJECT_ID)
    this?.removeExtra(EXTRA_COUNTER_LAUNCH_ID)
}

private const val SPLASH_EXIT_DURATION_MILLIS = 760L
private const val SPLASH_REVEAL_MILLIS = 640f
private const val SPLASH_FADE_MILLIS = 120f
private const val SPLASH_LOGO_INSET = 0.1f

private fun createSplashExitAnimator(
    splash: SplashScreenViewProvider,
    logo: SplashLogoDrawable,
    onFinished: () -> Unit,
): ValueAnimator {
    val icon = splash.iconView
    (icon as? ImageView)?.setImageDrawable(null)
    val insetX = (icon.width * SPLASH_LOGO_INSET).toInt()
    val insetY = (icon.height * SPLASH_LOGO_INSET).toInt()
    logo.setBounds(insetX, insetY, icon.width - insetX, icon.height - insetY)
    icon.overlay.add(logo)
    return ValueAnimator.ofFloat(0f, 1f).apply {
        duration = SPLASH_EXIT_DURATION_MILLIS
        interpolator = LinearInterpolator()
        addUpdateListener {
            val elapsed = (it.animatedValue as Float) * SPLASH_EXIT_DURATION_MILLIS
            logo.elapsedMillis = elapsed
            splash.view.alpha = 1f - ((elapsed - SPLASH_REVEAL_MILLIS) / SPLASH_FADE_MILLIS).coerceIn(0f, 1f)
        }
        doOnEnd {
            icon.overlay.remove(logo)
            splash.remove()
            onFinished()
        }
    }
}

@Composable
private fun StartupContent(
    checkDatabaseRecovery: suspend (Boolean) -> Boolean,
    recoveryDarkTheme: @Composable () -> Boolean?,
    onRecoveryThemeReady: (Boolean) -> Unit,
    onBack: () -> Unit,
    onRestored: () -> Unit,
    content: @Composable () -> Unit,
) {
    var recovery by remember { mutableStateOf<Boolean?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        recovery = checkDatabaseRecovery(attempt > 0)
    }
    when (recovery ?: return) {
        true -> {
            val dark = recoveryDarkTheme() ?: return
            SideEffect { onRecoveryThemeReady(dark) }
            KnitToolsTheme(isDarkTheme = dark) {
                BackupScreen(
                    onBack = onBack,
                    onRestored = onRestored,
                    onRetryOpen = {
                        recovery = null
                        attempt++
                    },
                )
            }
        }

        false -> {
            content()
        }
    }
}

private suspend fun checkStartupDatabase(
    ioDispatcher: CoroutineDispatcher,
    retry: Boolean,
    openHelper: () -> SupportSQLiteOpenHelper,
): Boolean =
    withContext(ioDispatcher) {
        val helper = openHelper()
        val recoverableHelper = helper as? RecoverableOpenHelper
        if (retry) recoverableHelper?.retryInitialOpen()
        try {
            helper.writableDatabase
            false
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            recoverableHelper?.failedInitialOpen == true
        }
    }

@Composable
internal fun InAppReviewRequestEffect(
    reviewEligible: Boolean,
    onRequest: suspend () -> Unit,
) {
    val currentEligibility by rememberUpdatedState(reviewEligible)
    val currentRequest by rememberUpdatedState(onRequest)
    LaunchedEffect(Unit) {
        snapshotFlow { currentEligibility }.filter { it }.collect {
            currentRequest()
        }
    }
}

@Composable
internal fun DownloadedUpdatePromptEffect(
    downloadedUpdatePromptId: Long,
    snackbarHostState: SnackbarHostState,
    onRestart: (Long) -> Unit,
) {
    var lastShownDownloadedUpdatePromptId by remember(snackbarHostState) { mutableLongStateOf(0L) }
    val updateMessage = stringResource(R.string.update_downloaded)
    val restartLabel = stringResource(R.string.restart)
    LaunchedEffect(downloadedUpdatePromptId, snackbarHostState) {
        if (downloadedUpdatePromptId > lastShownDownloadedUpdatePromptId) {
            lastShownDownloadedUpdatePromptId = downloadedUpdatePromptId
            val result =
                snackbarHostState.showSnackbar(
                    message = updateMessage,
                    actionLabel = restartLabel,
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite,
                )
            if (result == SnackbarResult.ActionPerformed) {
                onRestart(downloadedUpdatePromptId)
            }
        }
    }
}

@Composable
internal fun TrialEndedDialog(
    endingSoon: Boolean,
    summary: String?,
    onSeePro: () -> Unit,
    onContinueFree: () -> Unit,
    offer: SelectedOneTimeOffer?,
    productStatus: BillingProductStatus,
    purchaseInFlight: Boolean,
    onRetry: () -> Unit,
    onPurchase: (SelectedOneTimeOffer) -> Unit,
    purchaseMessage: Int?,
) {
    val canBuy = !endingSoon && offer != null && productStatus == BillingProductStatus.Available
    AlertDialog(
        onDismissRequest = onContinueFree,
        title = {
            Text(stringResource(if (endingSoon) R.string.trial_three_days_left else R.string.trial_ended_screen_title))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
            ) {
                summary?.let { Text(it) }
                val retentionBody = if (endingSoon) R.string.journey_keep_content else R.string.pro_trial_ended_body
                Text(stringResource(retentionBody))
                if (!endingSoon) ProPriceDetails(offer, productStatus, false, onRetry)
                purchaseMessage?.let { Text(stringResource(it)) }
            }
        },
        confirmButton = {
            TextButton(
                colors = actionTextButtonColors(),
                onClick = { if (canBuy) onPurchase(offer) else onSeePro() },
                enabled = !purchaseInFlight,
            ) {
                Text(
                    if (canBuy) {
                        stringResource(R.string.pro_buy_for_price, offer.formattedPrice)
                    } else {
                        stringResource(R.string.pro_prompt_see_pro)
                    },
                )
            }
        },
        dismissButton = {
            CancelButton(
                onClick = onContinueFree,
                text =
                    stringResource(
                        if (endingSoon) R.string.trial_notice_acknowledge else R.string.pro_continue_free,
                    ),
            )
        },
    )
}
