package com.pgrecap.app.data.remote

import kotlinx.serialization.Serializable

/* Request/response shapes for the PG Recap AI server. See docs/API.md. */

@Serializable
data class ServerHealth(
    val status: String,
    val version: String? = null,
    val capabilities: List<String> = emptyList()
)

@Serializable
data class TranslateRequest(
    val text: String,
    val sourceLang: String = "en",
    val targetLang: String = "my",
    val style: String = "natural"
)

@Serializable
data class TranslateResponse(val translatedText: String)

@Serializable
data class VoiceDto(
    val id: String,
    val name: String,
    val gender: String? = null,
    val language: String = "my",
    val style: String? = null
)

@Serializable
data class VoicesResponse(val voices: List<VoiceDto> = emptyList())

@Serializable
data class TtsRequest(
    val text: String,
    val voiceId: String,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val language: String = "my"
)

@Serializable
data class TranscribeRequest(
    val uploadId: String,
    val sourceLang: String = "en",
    val translateTo: String? = "my"
)

/** Long-running work (transcription, TTS) is returned as a job the app polls. */
@Serializable
data class JobStatus(
    val jobId: String,
    val status: String,              // queued | running | succeeded | failed
    val progress: Float = 0f,        // 0.0 .. 1.0
    val resultUrl: String? = null,
    val error: String? = null
)

@Serializable
data class CreateUploadRequest(
    val clientKey: String,           // stable per project: lets the server resume uploads
    val fileName: String,
    val sizeBytes: Long,
    val chunkSize: Int
)

@Serializable
data class UploadSession(
    val uploadId: String,
    val nextChunkIndex: Int = 0,
    val completed: Boolean = false
)

/* --- Alternating male / female voices: POST /v1/tts/dialogue --- */

@Serializable
data class DialogueLine(
    val text: String,
    val voiceId: String? = null
)

@Serializable
data class DialogueRequest(
    val lines: List<DialogueLine>,
    val gapMs: Int = 250,
    val startWithFemale: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f
)

/** The two Burmese neural voices the server offers. */
object BurmeseVoices {
    const val MALE = "my-MM-ThihaNeural"
    const val FEMALE = "my-MM-NilarNeural"

    fun isFemale(voiceId: String?) = voiceId == FEMALE

    /** Male on even lines, female on odd ones (or the other way round). */
    fun alternating(index: Int, startWithFemale: Boolean = false): String {
        val maleTurn = if (startWithFemale) index % 2 == 1 else index % 2 == 0
        return if (maleTurn) MALE else FEMALE
    }
}

/* --- Public YouTube details: GET /v1/youtube/info?url=... --- */

@Serializable
data class YouTubeInfo(
    val videoId: String,
    val watchUrl: String,
    val title: String? = null,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    val language: String? = null,
    /** Whether YouTube reports captions on the video. Downloading them still needs permission. */
    val captionsAvailable: Boolean? = null,
    val captionsNote: String? = null,
    val note: String? = null,
    val source: List<String> = emptyList()
)
