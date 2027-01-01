package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker that keeps DownloadManager status synchronized
 * in Room and posts completion notifications even when the app is minimized/closed.
 */
class DownloadSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = ClipFetchDatabase.getInstance(applicationContext)
        val repo = DownloadRepository(
            context = applicationContext,
            downloadDao = db.downloadDao(),
            bookmarkDao = db.bookmarkDao()
        )

        val activeBefore = db.downloadDao().getActiveOnce()
        if (activeBefore.isEmpty()) return Result.success()

        val completedTitles = repo.refreshStatuses(activeBefore)
        completedTitles.forEach { title ->
            postCompletionNotification(title)
        }

        val activeAfter = db.downloadDao().getActiveOnce()
        if (activeAfter.isNotEmpty() && runAttemptCount < 20) {
            val next = OneTimeWorkRequestBuilder<DownloadSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInitialDelay(12, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                DownloadRepository.SYNC_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                next
            )
        }
        return Result.success()
    }

    private fun postCompletionNotification(title: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "clipfetch_downloads_complete"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Download Completed",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when ClipFetch finishes saving authorized media"
            }
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Download completed")
            .setContentText(title)
            .setAutoCancel(true)
            .build()
        manager.notify(title.hashCode(), notification)
    }
}
