package com.pgrecap.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pgrecap.app.PGRecapApp
import com.pgrecap.app.R
import com.pgrecap.app.data.remote.AiResult
import com.pgrecap.app.data.remote.FailureReason
import com.pgrecap.app.data.remote.RemoteAiService

/**
 * Uploads a project's video to the AI server in the background.
 * Runs as a foreground job (with a progress notification) so long uploads
 * are not killed after WorkManager's normal 10-minute limit.
 */
class VideoUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PGRecapApp).container
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return fail("Missing project id")
        val uriString = inputData.getString(KEY_URI) ?: return fail("Missing video")
        val fileName = inputData.getString(KEY_FILE_NAME) ?: "video"
        val size = inputData.getLong(KEY_SIZE, -1L)

        val service = container.aiServiceProvider.current()
        if (service !is RemoteAiService) {
            return fail("AI server is not connected. Add a server URL in Settings first.")
        }

        val notificationId = projectId.hashCode()
        runCatching { setForeground(foregroundInfo(notificationId, 0)) }

        var lastPercent = -1
        val result = service.uploadVideo(
            clientKey = projectId,
            fileName = fileName,
            uri = Uri.parse(uriString),
            sizeBytes = size,
            resolver = applicationContext.contentResolver
        ) { progress ->
            val percent = (progress * 100).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                setProgress(workDataOf(KEY_PROGRESS to progress))
                runCatching { setForeground(foregroundInfo(notificationId, percent)) }
            }
        }

        return when (result) {
            is AiResult.Success -> Result.success(workDataOf(KEY_UPLOAD_ID to result.data.uploadId))
            is AiResult.Failure ->
                if (result.reason == FailureReason.NETWORK && runAttemptCount < MAX_RETRIES) Result.retry()
                else fail(result.message)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(inputData.getString(KEY_PROJECT_ID).hashCode(), 0)

    private fun fail(message: String) = Result.failure(workDataOf(KEY_ERROR to message))

    private fun foregroundInfo(notificationId: Int, percent: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Video uploads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle("PG Recap · Uploading video")
            .setContentText("$percent%")
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val KEY_PROJECT_ID = "project_id"
        const val KEY_URI = "uri"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_SIZE = "size"
        const val KEY_PROGRESS = "progress"
        const val KEY_UPLOAD_ID = "upload_id"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "uploads"
        private const val MAX_RETRIES = 5
    }
}
