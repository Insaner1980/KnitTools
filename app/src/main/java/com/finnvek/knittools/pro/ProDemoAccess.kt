package com.finnvek.knittools.pro

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.editPreferencesSafely
import com.finnvek.knittools.data.datastore.safePreferencesData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

private val Context.proDemoStore by preferencesDataStore(name = "pro_demo_access")
private val verifiedCredential = stringPreferencesKey("verified_credential")

@Singleton
class ProDemoAccess
    internal constructor(
        private val store: DataStore<Preferences>,
        private val verifier: String,
        closedTest: Boolean = false,
    ) {
        @Inject
        constructor(
            @ApplicationContext context: Context,
        ) : this(context.proDemoStore, VERIFIER, context.resources.getBoolean(R.bool.closed_test_pro))

        // Keep test access in this build only. Never persist it as a demo code or a purchase.
        val active =
            if (closedTest) {
                flowOf(true)
            } else {
                store.safePreferencesData.map { it[verifiedCredential] == verifier }.distinctUntilChanged()
            }

        suspend fun activate(code: String): Boolean {
            val normalized = code.trim().uppercase(java.util.Locale.ROOT)
            if (normalized.length != 32 || !normalized.all { it in '0'..'9' || it in 'A'..'F' }) return false
            val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.US_ASCII))
            if (digest.toHexString() != verifier) return false
            return store.editPreferencesSafely { it[verifiedCredential] = verifier }
        }

        suspend fun deactivate(): Boolean = store.editPreferencesSafely { it.remove(verifiedCredential) }

        private companion object {
            const val VERIFIER = "91998a6bfef41b87b12477c0f3ead82719f7fdf6870dc0da4cd99950cb34cb3a"
        }
    }
