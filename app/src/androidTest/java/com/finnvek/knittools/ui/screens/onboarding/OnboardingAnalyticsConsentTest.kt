package com.finnvek.knittools.ui.screens.onboarding

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.PrivacyChoices
import com.finnvek.knittools.domain.model.OnboardingDraft
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OnboardingAnalyticsConsentTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val draft = OnboardingDraft("synthetic")

    @Test fun draftsSurviveRotationAndPolicyVisitButOnlyContinueConfirmsThem() {
        val opened = mutableListOf<Intent>()
        var browserAvailable = true
        val browser =
            object : ContextWrapper(context) {
                override fun startActivity(intent: Intent) {
                    if (!browserAvailable) throw ActivityNotFoundException()
                    opened += intent
                }
            }
        val snapshot = PrivacyChoices()
        val confirmed = mutableListOf<Triple<PrivacyChoices, Boolean, Boolean>>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalContext provides browser) {
                KnitToolsTheme {
                    OnboardingScreen(
                        draft = draft,
                        price = OnboardingPriceState(ready = true),
                        busy = false,
                        messageRes = null,
                        actions =
                            OnboardingActions(
                                confirmWelcome = { old, usage, crash -> confirmed += Triple(old, usage, crash) },
                            ),
                        privacyChoices = snapshot,
                    )
                }
            }
        }
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertCountEquals(2)
        val usage = compose.onNodeWithText(context.getString(R.string.usage_analytics))
        val crash = compose.onNodeWithText(context.getString(R.string.crash_reports))
        val next = compose.onNodeWithTag("onboarding_next")
        usage.assertIsOff()
        crash.assertIsOff().assertIsEnabled()
        next.assertIsEnabled()
        usage.performScrollTo().performClick().assertIsOn()
        crash.performScrollTo().performClick().assertIsOn()
        restoration.emulateSavedInstanceStateRestore()
        usage.assertIsOn()
        crash.assertIsOn()
        val link = compose.onNodeWithText(context.getString(R.string.privacy_policy_link))
        link.performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(Intent.ACTION_VIEW, opened.single().action)
            assertEquals("https://finnvek.com/privacy#knittools", opened.single().dataString)
            assertTrue(opened.single().hasCategory(Intent.CATEGORY_BROWSABLE))
            browserAvailable = false
        }
        link.performClick()
        compose.runOnIdle { assertTrue(confirmed.isEmpty()) }
        next.performClick()
        compose.runOnIdle { assertEquals(listOf(Triple(snapshot, true, true)), confirmed) }
    }

    @Test fun newerSettingsDecisionInvalidatesPendingDraftAndContinueWaitsForConfirmedState() {
        val choices = mutableStateOf<PrivacyChoices?>(null)
        val busy = mutableStateOf(false)
        val confirmed = mutableListOf<Triple<PrivacyChoices, Boolean, Boolean>>()
        compose.setContent {
            KnitToolsTheme {
                OnboardingScreen(
                    draft = draft,
                    price = OnboardingPriceState(ready = true),
                    busy = busy.value,
                    messageRes = null,
                    actions =
                        OnboardingActions(
                            confirmWelcome = { old, usage, crash -> confirmed += Triple(old, usage, crash) },
                        ),
                    privacyChoices = choices.value,
                )
            }
        }
        val next = compose.onNodeWithTag("onboarding_next")
        val usage = compose.onNodeWithText(context.getString(R.string.usage_analytics))
        next.assertIsNotEnabled()
        compose.runOnIdle { choices.value = PrivacyChoices() }
        usage.performScrollTo().performClick().assertIsOn()
        val crash = compose.onNodeWithText(context.getString(R.string.crash_reports))
        compose.runOnIdle { choices.value = null }
        usage.assertIsOn().assertIsNotEnabled()
        next.assertIsNotEnabled()
        compose.runOnIdle { choices.value = PrivacyChoices() }
        usage.assertIsOn().assertIsEnabled()
        crash.assertIsOff()
        val newer = PrivacyChoices(usage = false, crash = true, revision = 1)
        compose.runOnIdle { choices.value = newer }
        usage.assertIsOff()
        crash.assertIsOn()
        compose.runOnIdle { busy.value = true }
        usage.assertIsNotEnabled()
        next.assertIsNotEnabled()
        compose.runOnIdle { busy.value = false }
        next.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(Triple(newer, false, true)), confirmed) }
    }
}
