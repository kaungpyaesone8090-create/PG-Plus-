package com.pgrecap.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pgrecap.app.data.project.VideoProject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

sealed interface UploadUiState {
    data object Idle : UploadUiState
    data object Waiting : UploadUiState
    data class Running(val progress: Float) : UploadUiState
    data class Done(val uploadId: String) : UploadUiState
    data class Failed(val message: String) : UploadUiState
}

class UploadScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context)

    private fun workName(projectId: String) = "upload-$projectId"

    fun enqueue(project: VideoProject) {
        val request = OneTimeWorkRequestBuilder<VideoUploadWorker>()
            .setInputData(
                workDataOf(
                    VideoUploadWorker.KEY_PROJECT_ID to project.id,
                    VideoUploadWorker.KEY_URI to project.videoUri,
                    VideoUploadWorker.KEY_FILE_NAME to project.title,
                    VideoUploadWorker.KEY_SIZE to project.sizeBytes
                )
            )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(workName(project.id), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(projectId: String) {
        workManager.cancelUniqueWork(workName(projectId))
    }

    fun observe(projectId: String): Flow<UploadUiState> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(projectId)).map { infos ->
            val info = infos.lastOrNull() ?: return@map UploadUiState.Idle
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> UploadUiState.Waiting
                WorkInfo.State.RUNNING ->
                    UploadUiState.Running(info.progress.getFloat(VideoUploadWorker.KEY_PROGRESS, 0f))
                WorkInfo.State.SUCCEEDED ->
                    UploadUiState.Done(info.outputData.getString(VideoUploadWorker.KEY_UPLOAD_ID).orEmpty())
                WorkInfo.State.FAILED ->
                    UploadUiState.Failed(
                        info.outputData.getString(VideoUploadWorker.KEY_ERROR) ?: "Upload failed"
                    )
                WorkInfo.State.CANCELLED -> UploadUiState.Idle
            }
        }
}
