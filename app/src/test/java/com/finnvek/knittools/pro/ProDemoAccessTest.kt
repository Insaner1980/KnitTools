package com.finnvek.knittools.pro

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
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
    fun closedTestUnlocksWithoutLeavingAccessInTheNextRegularBuild() =
        runTest {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { folder.root.resolve("demo.preferences_pb") },
                )
            assertTrue(ProDemoAccess(store, "unused", closedTest = true).active.first())
            val savedPreferences = store.data.first()
            assertTrue(savedPreferences.asMap().isEmpty())
            assertFalse(ProDemoAccess(store, "unused").active.first())
        }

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
            val digest = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).toHexString()
            val access = ProDemoAccess(store, digest)
            assertFalse(access.active.first())
            assertFalse(access.activate("invalid"))
            assertFalse(access.activate("B".repeat(32)))
            assertTrue(access.activate(code.lowercase()))
            assertTrue(ProDemoAccess(store, digest).active.first())
            assertFalse(ProDemoAccess(store, "different").active.first())
            assertTrue(access.deactivate())
            assertFalse(access.active.first())
        }
}
