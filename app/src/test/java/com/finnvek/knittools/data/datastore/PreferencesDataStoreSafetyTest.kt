package com.finnvek.knittools.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException

class PreferencesDataStoreSafetyTest {
    @Test
    fun `failed migration prevents the platform locale change`() =
        runTest {
            assertFalse(
                setPlatformAppLanguage(
                    finishMigration = { false },
                    applyLocale = { error("The locale changed before the migration finished") },
                    syncMirror = { error("The mirror was written before migration finished") },
                ),
            )
        }

    @Test
    fun `platform language setter returns the mirror write result`() =
        runTest {
            for (mirrorSaved in listOf(false, true)) {
                val steps = mutableListOf<String>()
                val saved =
                    setPlatformAppLanguage(
                        finishMigration = { steps.add("migration") },
                        applyLocale = { steps.add("locale") },
                        syncMirror = {
                            steps.add("mirror")
                            mirrorSaved
                        },
                    )
                assertEquals(mirrorSaved, saved)
                assertEquals(listOf("migration", "locale", "mirror"), steps)
            }
        }

    @Test
    fun `observation recovers after an IO read failure`() =
        runTest {
            val store = mockk<DataStore<Preferences>>()
            val recovered = preferencesOf(stringPreferencesKey("name") to "Recovered")
            var attempts = 0
            every { store.data } returns
                flow {
                    if (++attempts == 1) throw IOException("Controlled preferences read failure")
                    emit(recovered)
                }

            assertEquals(listOf(emptyPreferences(), recovered), store.safePreferencesData.take(2).toList())
        }
}
