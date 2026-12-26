package com.finnvek.knittools.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.di.AppDispatchers
import com.finnvek.knittools.pro.ProFeature
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class CounterWidgetActions : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        val action =
            intent?.action ?: return
        val appContext = context.applicationContext
        val entryPoint = widgetEntryPoint(appContext)
        val pendingResult = goAsync()

        entryPoint.applicationScope().launch(AppDispatchers.Main) {
            try {
                suspend fun dispatch() =
                    withContext(entryPoint.ioDispatcher()) {
                        handleAction(
                            appContext,
                            action,
                            intent.data?.lastPathSegment?.toLongOrNull(),
                            intent.getIntExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                AppWidgetManager.INVALID_APPWIDGET_ID,
                            ),
                            entryPoint,
                        )
                    }
                if (action == ACTION_RETRY) dispatch() else tapMutex.withLock { dispatch() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Widget-toiminto on best effort; finish() ajetaan silti aina, eikä käyttäjädataa lokiteta.
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAction(
        context: Context,
        action: String,
        renderedProjectId: Long?,
        appWidgetId: Int,
        entryPoint: WidgetEntryPoint = widgetEntryPoint(context),
    ) {
        if (action == ACTION_RETRY) {
            withTimeoutOrNull(RETRY_TIMEOUT_MS) {
                entryPoint.billingManager().restorePurchasesWithResult()
                CounterWidgetState.refreshAll(context)
            }
            return
        }
        if (!entryPoint.proManager().hasFeatureAfterInitialLoad(ProFeature.WIDGET)) {
            return
        }

        val widgetAction = action.toWidgetAction() ?: return
        val repository = entryPoint.counterRepository()
        val changed =
            renderedProjectId?.let { projectId ->
                CounterWidgetState.changeCountIfCurrent(context, projectId) {
                    isInstalled(context, appWidgetId) &&
                        repository.applyWidgetCountChange(projectId, widgetAction.increments)
                }
            } ?: false
        try {
            val latestShared = CounterWidgetState.load(context)
            val resolved = repository.resolveWidgetDisplayData(context, listOf(latestShared))
            CounterWidgetState.replaceIfCurrent(context, latestShared, resolved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Refresh can render the committed count directly from the repository.
        }
        CounterWidgetState.refreshAll(context)
        if (changed) entryPoint.analytics().trackFromWidget(UsageEvent.WIDGET_COUNTER_CHANGED)
    }

    private fun widgetEntryPoint(context: Context): WidgetEntryPoint =
        EntryPointAccessors.fromApplication(
            context,
            WidgetEntryPoint::class.java,
        )

    private fun isInstalled(
        context: Context,
        appWidgetId: Int,
    ): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        val provider = ComponentName(context, CounterWidgetReceiver::class.java)
        return appWidgetId in AppWidgetManager.getInstance(context).getAppWidgetIds(provider)
    }

    private fun String.toWidgetAction(): WidgetCounterAction? =
        when (this) {
            ACTION_INCREMENT -> {
                WidgetCounterAction.Increment
            }

            ACTION_DECREMENT -> {
                WidgetCounterAction.Decrement
            }

            else -> {
                null
            }
        }

    private val WidgetCounterAction.increments: Boolean
        get() = this == WidgetCounterAction.Increment

    companion object {
        private val tapMutex = Mutex()
        private const val RETRY_TIMEOUT_MS = 8_000L
        private const val ACTION_INCREMENT = "com.finnvek.knittools.widget.INCREMENT"
        private const val ACTION_DECREMENT = "com.finnvek.knittools.widget.DECREMENT"
        private const val ACTION_RETRY = "com.finnvek.knittools.widget.RETRY"

        fun retryIntent(context: Context): Intent =
            Intent(context, CounterWidgetActions::class.java).setAction(ACTION_RETRY)

        fun incrementIntent(
            context: Context,
            projectId: Long,
            appWidgetId: Int,
        ): Intent = countIntent(context, ACTION_INCREMENT, projectId, appWidgetId)

        fun decrementIntent(
            context: Context,
            projectId: Long,
            appWidgetId: Int,
        ): Intent = countIntent(context, ACTION_DECREMENT, projectId, appWidgetId)

        private fun countIntent(
            context: Context,
            action: String,
            projectId: Long,
            appWidgetId: Int,
        ): Intent =
            Intent(context, CounterWidgetActions::class.java)
                .setAction(action)
                .setData("knittools://widget/$appWidgetId/$projectId".toUri())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
    }
}
