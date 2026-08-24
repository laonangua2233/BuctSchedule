package com.buct.schedule.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.buct.schedule.BuctApp
import java.util.concurrent.TimeUnit

/** 每 15 分钟刷新一次桌面小组件（AppWidget 系统最小 30 分钟，WorkManager 可达 15 分钟）。 */
class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BuctApp ?: return Result.success()
        WidgetUpdater.update(applicationContext, app.container.repository, app.container.settings)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "widget_refresh_periodic"

        fun ensure(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
