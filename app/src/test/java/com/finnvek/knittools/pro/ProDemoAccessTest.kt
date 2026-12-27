package com.finnvek.knittools.pro

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class ProDemoAccessTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun accessPersistsUntilExitAndRejectsIncorrectOrRetiredCodes() =
        runTest {
            val store =
                PreferenceDataStoreFactory.create(
                    storage =
                        OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                            folder.root
                                .resolve("demo.preferences_pb")
                                .path
                                .toPath()
                        },
                    scope = backgroundScope,
                )
            val code = "A".repeat(32)
            val proof = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).toHexString()
            val digest = MessageDigest.getInstance("SHA-256").digest(proof.toByteArray()).toHexString()
            val access = ProDemoAccess(store, digest)
            assertFalse(access.active.first())
            store.edit { it[stringPreferencesKey("verified_credential")] = proof }
            assertFalse(access.active.first())
            store.edit { it[stringPreferencesKey("activation_proof")] = digest }
            assertFalse(access.active.first())
            assertFalse(access.activate("invalid"))
            assertFalse(access.activate("B".repeat(32)))
            assertTrue(access.activate(code.lowercase()))
            assertTrue(ProDemoAccess(store, digest).active.first())
            val savedPreferences = store.data.first().asMap()
            assertFalse(savedPreferences.containsValue(code))
            assertFalse(ProDemoAccess(store, "different").activate(code))
            assertFalse(ProDemoAccess(store, "different").active.first())
            assertTrue(access.deactivate())
            assertFalse(access.active.first())
            assertTrue(access.activate("  $code\n"))
            assertTrue(access.active.first())
        }
}
