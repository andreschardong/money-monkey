package com.andreschardong.moneymonkey.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.andreschardong.moneymonkey.MoneyMonkeyApp
import com.andreschardong.moneymonkey.data.ApiException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** When the widget's numbers are read again. All of it waits for a network connection. */
object WidgetRefresh {
    private const val PERIODIC = "widget-refresh"
    private const val ONCE = "widget-refresh-now"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Every half hour for as long as a widget is on the home screen, starting now. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWidgetWorker>(30, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Once, soon: someone signed in, or the app was opened. */
    fun now(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWidgetWorker>().setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** Redraws the widgets from what [WidgetStore] holds. */
    suspend fun redraw(context: Context) = NetWorthWidget().updateAll(context)
}

/** Reads the numbers in the background and hands them to the widget. Does nothing while no widget is placed. */
class RefreshWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val widgets = GlanceAppWidgetManager(applicationContext).getGlanceIds(NetWorthWidget::class.java)
        if (widgets.isEmpty()) return Result.success()

        val container = (applicationContext as MoneyMonkeyApp).container
        val state = try {
            loadWidgetState(container.auth, container.portfolios, container.displayCurrency.code, System.currentTimeMillis())
        } catch (e: ApiException) {
            // A session the server no longer accepts is "signed out"; anything else is the server's trouble.
            if (e.status == 401) WidgetState.SignedOut else return retryLater()
        } catch (e: IOException) {
            return retryLater()
        }
        container.widget.save(state)
        WidgetRefresh.redraw(applicationContext)
        return Result.success()
    }

    /** The old numbers stay, with the time they were read. WorkManager tries again, waiting longer each time. */
    private fun retryLater(): Result = if (runAttemptCount < 3) Result.retry() else Result.failure()
}
