package com.finnvek.knittools.pro

import android.app.Activity
import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.finnvek.knittools.data.datastore.editPreferencesSafely
import com.finnvek.knittools.data.datastore.safePreferencesData
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InAppReviewManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val requestMutex = Mutex()

        @Volatile private var launchedInProcess = false

        val reviewEligibility: Flow<Boolean> =
            context.reviewDataStore.safePreferencesData
                .map { prefs ->
                    shouldRequestReview(
                        reviewRequested = prefs[KEY_REVIEW_REQUESTED] == true,
                        actionCount = prefs[KEY_ACTION_COUNT] ?: 0,
                    )
                }.distinctUntilChanged()

        /**
         * Tallentaa käyttäjän toiminnon (esim. laskurin increment/decrement).
         * Kun raja ylittyy, arvostelu voidaan pyytää.
         */
        suspend fun recordAction() {
            context.reviewDataStore.editPreferencesSafely { prefs ->
                prefs[KEY_ACTION_COUNT] = nextActionCount(prefs[KEY_ACTION_COUNT] ?: 0)
                if (launchedInProcess) prefs[KEY_REVIEW_REQUESTED] = true
            }
        }

        /**
         * Pyytää arvostelua jos ehdot täyttyvät:
         * - Arvostelua ei ole vielä pyydetty
         * - Toimintoja on kertynyt riittävästi
         *
         * Google rajoittaa näyttötiheyttä omalla kiintiöllään, mutta sovelluksen
         * oma käyttöraja estää liian aikaisen pyynnön ja turhat API-kutsut.
         */
        suspend fun maybeRequestReview(activity: Activity) {
            if (!requestMutex.tryLock()) return
            try {
                if (launchedInProcess || !reviewEligibility.first()) return
                val manager = ReviewManagerFactory.create(context)
                val reviewInfo = manager.requestReviewFlow().await()
                val requestContext = currentCoroutineContext()
                requestContext.ensureActive()
                if (!activity.canLaunchReview()) return
                withContext(NonCancellable) {
                    if (!recordReviewLaunch()) return@withContext
                    if (!requestContext.isActive || !activity.canLaunchReview()) {
                        context.reviewDataStore.editPreferencesSafely { it.remove(KEY_REVIEW_REQUESTED) }
                        return@withContext
                    }
                    launchedInProcess = true
                    manager.launchReviewFlow(activity, reviewInfo)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Play review is optional. Keep the app usable after a failed request.
            } finally {
                requestMutex.unlock()
            }
        }

        private fun Activity.canLaunchReview(): Boolean =
            !isFinishing && !isDestroyed &&
                (this !is LifecycleOwner || lifecycle.currentState == Lifecycle.State.RESUMED)

        private suspend fun recordReviewLaunch(): Boolean {
            repeat(2) {
                if (context.reviewDataStore.editPreferencesSafely { it[KEY_REVIEW_REQUESTED] = true }) return true
            }
            return false
        }

        companion object {
            private val Context.reviewDataStore by preferencesDataStore(
                name = "review_state",
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            )
            private val KEY_REVIEW_REQUESTED = booleanPreferencesKey("review_requested")
            private val KEY_ACTION_COUNT = intPreferencesKey("action_count")
            const val ACTIONS_THRESHOLD = 20

            internal fun nextActionCount(current: Int): Int = current.coerceIn(0, Int.MAX_VALUE - 1) + 1

            internal fun shouldRequestReview(
                reviewRequested: Boolean,
                actionCount: Int,
            ): Boolean = !reviewRequested && actionCount >= ACTIONS_THRESHOLD
        }
    }
