package com.pgrecap.app.data.remote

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
    suspend fun synthesize(request: TtsRequest): AiResult<JobStatus>
    suspend fun transcribe(request: TranscribeRequest): AiResult<JobStatus>
    suspend fun job(jobId: String): AiResult<JobStatus>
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
    override suspend fun synthesize(request: TtsRequest) = fail()
    override suspend fun transcribe(request: TranscribeRequest) = fail()
    override suspend fun job(jobId: String) = fail()
}
