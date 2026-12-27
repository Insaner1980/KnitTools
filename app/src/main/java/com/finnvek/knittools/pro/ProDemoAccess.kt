package com.finnvek.knittools.pro

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.finnvek.knittools.data.datastore.editPreferencesSafely
import com.finnvek.knittools.data.datastore.safePreferencesData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

private val Context.proDemoStore by preferencesDataStore(name = "pro_demo_access")
private val activationProof = stringPreferencesKey("activation_proof")

@Singleton
class ProDemoAccess
    internal constructor(
        private val store: DataStore<Preferences>,
        private val verifier: String,
    ) {
        @Inject
        constructor(
            @ApplicationContext context: Context,
        ) : this(context.proDemoStore, VERIFIER)

        val active =
            store.safePreferencesData
                .map { preferences -> preferences[activationProof]?.let(::digest) == verifier }
                .distinctUntilChanged()

        suspend fun activate(code: String): Boolean {
            val normalized = code.trim().uppercase(java.util.Locale.ROOT)
            if (normalized.length != 32 || !normalized.all { it in '0'..'9' || it in 'A'..'F' }) return false
            val proof = digest(normalized)
            if (digest(proof) != verifier) return false
            return store.editPreferencesSafely { it[activationProof] = proof }
        }

        suspend fun deactivate(): Boolean = store.editPreferencesSafely { it.remove(activationProof) }

        private fun digest(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII)).toHexString()

        private companion object {
            // The app contains only a verifier. Neither the input nor the device proof is bundled.
            const val VERIFIER = "97409445b0a09fdbbfd089ee538072fe554e6d8ce39c95ccbacd9577347633bb"
        }
    }
