package com.finnvek.knittools.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PrivacyChoicesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun withStore(block: suspend (DataStore<Preferences>) -> Unit) =
        runBlocking {
            val job = SupervisorJob()
            val store =
                PreferenceDataStoreFactory.create(
                    storage =
                        OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                            File(folder.root, "choices.preferences_pb").path.toPath()
                        },
                    scope = CoroutineScope(Dispatchers.IO + job),
                )
            try {
                block(store)
            } finally {
                job.cancelAndJoin()
            }
        }

    @Test fun `legacy explicit decisions keep their previous scope and malformed preferences stay off`() {
        for (choice in listOf(true, false)) {
            val migrated = mutablePreferencesOf(USAGE_ANALYTICS_ENABLED to choice).readPrivacyChoices()
            assertEquals(choice, migrated.usage)
            assertEquals(1, migrated.usageNotice)
            assertNull(migrated.crash)
        }
        assertNull(mutablePreferencesOf().readPrivacyChoices().usage)
        val wrongType = stringPreferencesKey("usage_analytics_enabled")
        assertNull(mutablePreferencesOf(wrongType to "yes").readPrivacyChoices().usage)
    }

    @Test fun `Welcome persists each combination atomically and identical confirmation is idempotent`() =
        withStore { store ->
            for (usage in listOf(false, true)) {
                for (crash in listOf(false, true)) {
                    val before = store.data.first().readPrivacyChoices()
                    assertTrue(store.writeWelcomeChoices(before, usage, crash))
                    val saved = store.data.first().readPrivacyChoices()
                    assertEquals(usage, saved.usage)
                    assertEquals(crash, saved.crash)
                    assertEquals(2, saved.usageNotice)
                    assertEquals(2, saved.crashNotice)
                    assertTrue(store.writeWelcomeChoices(before, usage, crash))
                    assertEquals(saved, store.data.first().readPrivacyChoices())
                }
            }
        }

    @Test fun `restored draft cannot undo newer withdrawal or off-on changes`() =
        withStore { store ->
            assertTrue(store.writeWelcomeChoices(PrivacyChoices(), true, false))
            val old = store.data.first().readPrivacyChoices()
            assertTrue(store.writeUsageAnalyticsConsent(false))
            assertFalse(store.writeWelcomeChoices(old, true, true))
            assertTrue(store.writeUsageAnalyticsConsent(true))
            assertFalse(store.writeWelcomeChoices(old, true, true))
            val updated = store.data.first().readPrivacyChoices()
            assertEquals(false, updated.crash)
            assertNotEquals(old.usageGeneration, updated.usageGeneration)
            assertTrue(store.declineUndecidedWelcomeChoices())
            assertEquals(updated, store.data.first().readPrivacyChoices())
        }

    @Test fun `a new crash grant cannot reuse the revoked queue and preserves usage consent`() =
        withStore { store ->
            assertTrue(store.writeWelcomeChoices(PrivacyChoices(), true, true))
            val first = store.data.first().readPrivacyChoices()
            assertFalse(first.crashGeneration.isNullOrEmpty())
            assertTrue(store.writeCrashConsent(true))
            assertEquals(first, store.data.first().readPrivacyChoices())
            assertTrue(store.writeCrashConsent(false))
            val revoked = store.data.first().readPrivacyChoices()
            assertNull(revoked.crashGeneration)
            assertTrue(revoked.usage == true)
            assertTrue(store.writeCrashConsent(true))
            val regranted = store.data.first().readPrivacyChoices()
            assertNotEquals(first.crashGeneration, regranted.crashGeneration)
            assertEquals(first.usageGeneration, regranted.usageGeneration)
        }

    @Test fun `skip declines unknown purposes and preserves confirmed decisions on disk`() {
        withStore { store ->
            assertTrue(store.declineUndecidedWelcomeChoices())
            val declined = store.data.first().readPrivacyChoices()
            assertEquals(false, declined.usage)
            assertEquals(false, declined.crash)
            store.edit {
                it.clear()
                it[USAGE_ANALYTICS_ENABLED] = true
            }
            assertTrue(store.declineUndecidedWelcomeChoices())
        }
        withStore { store ->
            val saved = store.data.first().readPrivacyChoices()
            assertEquals(true, saved.usage)
            assertEquals(1, saved.usageNotice)
            assertEquals(false, saved.crash)
        }
    }
}
