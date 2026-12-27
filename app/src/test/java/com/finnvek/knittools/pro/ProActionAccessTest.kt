package com.finnvek.knittools.pro

import com.finnvek.knittools.BuildConfig
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ProActionAccessTest {
    @Before
    fun setUp() {
        mockkObject(ProPolicyTestControl)
        every { ProPolicyTestControl.isActive } returns true
    }

    @After
    fun tearDown() {
        unmockkObject(ProPolicyTestControl)
    }

    @Test
    fun `every action context resolves each status readiness and existing content combination`() {
        contexts.forEach { (context, feature) ->
            val flags = listOf(true to false, true to true, false to false, false to true)
            for ((needsEntitlement, alreadyUnlocked) in flags) {
                ProStatus.entries.forEach { status ->
                    val expected =
                        if (!needsEntitlement || alreadyUnlocked) {
                            ProActionAccess.Allowed
                        } else {
                            when (status) {
                                ProStatus.TRIAL_NOT_STARTED, ProStatus.TRIAL_EXPIRED -> ProActionAccess.Locked
                                ProStatus.TRIAL_ACTIVE -> ProActionAccess.Trial
                                ProStatus.PRO_PURCHASED, ProStatus.DEMO -> ProActionAccess.Allowed
                            }
                        }
                    listOf(false, true).forEach { ready ->
                        assertEquals(
                            "$context $status ready=$ready needs=$needsEntitlement unlocked=$alreadyUnlocked",
                            if (ready) expected else ProActionAccess.Unknown,
                            proActionAccess(ProState(status), ready, feature, needsEntitlement, alreadyUnlocked),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `debug override permits advanced actions without claiming a trial or purchase`() {
        every { ProPolicyTestControl.isActive } returns false
        val state = ProState(ProStatus.TRIAL_EXPIRED)
        val expected = if (BuildConfig.DEBUG) ProActionAccess.Allowed else ProActionAccess.Locked
        ProFeature.entries.forEach { feature ->
            assertEquals(expected, proActionAccess(state, ready = true, feature = feature))
            assertEquals(ProActionAccess.Unknown, proActionAccess(state, ready = false, feature = feature))
        }
        assertEquals(ProStatus.TRIAL_EXPIRED, state.status)
    }

    private val contexts =
        listOf(
            "New project" to ProFeature.UNLIMITED_PROJECTS,
            "Reactivate" to ProFeature.UNLIMITED_PROJECTS,
            "Save PDF new project" to ProFeature.UNLIMITED_PROJECTS,
            "Add note" to ProFeature.NOTES,
            "Add photo" to ProFeature.PROGRESS_PHOTOS,
            "Add yarn" to ProFeature.UNLIMITED_YARN,
            "Save to My Yarn" to ProFeature.UNLIMITED_YARN,
            "Add counter" to ProFeature.MULTIPLE_COUNTERS,
            "Shaping" to ProFeature.SHAPING_COUNTER,
            "Repeat section" to ProFeature.REPEAT_SECTION,
            "Add reminder" to ProFeature.ROW_REMINDERS,
            "Photos to PDF" to ProFeature.PATTERN_CAMERA_SCAN,
            "Compact repeat" to ProFeature.SECONDARY_COUNTER,
            "Pin widget" to ProFeature.WIDGET,
            "Guide insights" to ProFeature.INSIGHTS_CHARTS,
        )
}
