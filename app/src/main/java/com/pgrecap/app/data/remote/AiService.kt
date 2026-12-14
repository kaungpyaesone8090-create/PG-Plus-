package com.pgrecap.app.data.remote

import kotlinx.coroutines.delay
import java.io.File

sealed interface AiResult<out T> {
    data class Success<T>(val data: T) : AiResult<T>
    data class Failure(val reason: FailureReason, val message: String) : AiResult<Nothing>
}

enum class FailureReason { NOT_CONFIGURED, NETWORK, SERVER, UNKNOWN }

/**
 * Everything the app asks of the AI server. UI code only talks to this interface,
 * so the backend can change without touching the screens.
 */
interface AiService {
    suspend fun health(): AiResult<ServerHealth>
    suspend fun translate(request: TranslateRequest): AiResult<TranslateResponse>
    suspend fun voices(): AiResult<List<VoiceDto>>

    /** Public details for a pasted YouTube link. Reads only; never downloads the video. */
    suspend fun youtubeInfo(url: String): AiResult<YouTubeInfo>
    suspend fun synthesize(request: TtsRequest): AiResult<JobStatus>

    /** Male and female voices taking turns in one audio file. */
    suspend fun dialogue(request: DialogueRequest): AiResult<JobStatus>

    suspend fun transcribe(request: TranscribeRequest): AiResult<JobStatus>
    suspend fun job(jobId: String): AiResult<JobStatus>

    /** Downloads a finished job's result into [target]. */
    suspend fun download(url: String, target: File): AiResult<File>
}

/**
 * Polls [jobId] until it finishes, reporting progress along the way.
 * Returns the final JobStatus, or a failure if the job failed or timed out.
 */
suspend fun AiService.awaitJob(
    jobId: String,
    timeoutMs: Long = 30L * 60 * 1000,
    onProgress: suspend (Float) -> Unit = {}
): AiResult<JobStatus> {
    val deadline = System.currentTimeMillis() + timeoutMs
    var delayMs = 1_000L
    while (true) {
        when (val result = job(jobId)) {
            is AiResult.Failure -> return result
            is AiResult.Success -> {
                val status = result.data
                onProgress(status.progress)
                when (status.status) {
                    "succeeded" -> return AiResult.Success(status)
                    "failed" -> return AiResult.Failure(
                        FailureReason.SERVER,
                        status.error ?: "The server reported that the job failed."
                    )
                }
            }
        }
        if (System.currentTimeMillis() > deadline) {
            return AiResult.Failure(FailureReason.SERVER, "The job is taking too long. Try again later.")
        }
        delay(delayMs)
        delayMs = (delayMs * 3 / 2).coerceAtMost(5_000L)
    }
}

/**
 * Used whenever no server is configured. It never fakes results:
 * every call returns a clear NOT_CONFIGURED failure.
 */
class NotConnectedAiService(
    private val message: String = "AI server is not connected yet. Add your server URL in Settings."
) : AiService {
    private fun fail() = AiResult.Failure(FailureReason.NOT_CONFIGURED, message)
    override suspend fun health() = fail()
    override suspend fun translate(request: TranslateRequest) = fail()
    override suspend fun voices() = fail()
    override suspend fun youtubeInfo(url: String) = fail()
    override suspend fun synthesize(request: TtsRequest) = fail()
    override suspend fun dialogue(request: DialogueRequest) = fail()
    override suspend fun transcribe(request: TranscribeRequest) = fail()
    override suspend fun job(jobId: String) = fail()
    override suspend fun download(url: String, target: File) = fail()
}
