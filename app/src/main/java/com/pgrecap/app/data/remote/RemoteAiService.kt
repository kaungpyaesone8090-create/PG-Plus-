package com.pgrecap.app.data.remote

import android.content.ContentResolver
import android.net.Uri
import com.pgrecap.app.data.settings.ServerSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** Talks to a real AI server over HTTP(S). */
class RemoteAiService private constructor(private val api: AiApi) : AiService {

    override suspend fun health() = call { api.health() }

    override suspend fun translate(request: TranslateRequest) = call { api.translate(request) }

    override suspend fun voices() = call { api.voices().voices }

    override suspend fun youtubeInfo(url: String) = call { api.youtubeInfo(url) }

    override suspend fun synthesize(request: TtsRequest) = call { api.tts(request) }

    override suspend fun dialogue(request: DialogueRequest) = call { api.dialogue(request) }

    override suspend fun transcribe(request: TranscribeRequest) = call { api.transcribe(request) }

    override suspend fun job(jobId: String) = call { api.job(jobId) }

    /** Streams a result file to disk, so a long voice-over never sits in memory. */
    override suspend fun download(url: String, target: File): AiResult<File> = call {
        val response = api.download(url)
        if (!response.isSuccessful) throw HttpException(response)
        val body = response.body() ?: throw IOException("The server sent an empty response.")
        withContext(Dispatchers.IO) {
            body.byteStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
        if (target.length() == 0L) throw IOException("The downloaded file is empty.")
        target
    }

    /**
     * Streams a (possibly 2-hour, multi-GB) video to the server in fixed-size chunks.
     * Only one chunk is held in memory. If the server already has some chunks
     * (same clientKey), the upload resumes from nextChunkIndex.
     */
    suspend fun uploadVideo(
        clientKey: String,
        fileName: String,
        uri: Uri,
        sizeBytes: Long,
        resolver: ContentResolver,
        onProgress: suspend (Float) -> Unit
    ): AiResult<UploadSession> = call {
        val session = api.createUpload(CreateUploadRequest(clientKey, fileName, sizeBytes, CHUNK_SIZE))
        if (!session.completed) {
            var index = session.nextChunkIndex
            val buffer = ByteArray(CHUNK_SIZE)
            val input = withContext(Dispatchers.IO) { resolver.openInputStream(uri) }
                ?: throw IOException("Cannot open the video file. Was it moved or deleted?")
            input.use { stream ->
                withContext(Dispatchers.IO) { skipFully(stream, index.toLong() * CHUNK_SIZE) }
                while (true) {
                    val read = withContext(Dispatchers.IO) { readChunk(stream, buffer) }
                    if (read <= 0) break
                    val response = api.uploadChunk(
                        session.uploadId,
                        index,
                        buffer.toRequestBody(OCTET_STREAM, 0, read)
                    )
                    if (!response.isSuccessful) throw HttpException(response)
                    index++
                    if (sizeBytes > 0) {
                        onProgress((index.toLong() * CHUNK_SIZE / sizeBytes.toFloat()).coerceAtMost(1f))
                    }
                }
            }
        }
        api.completeUpload(session.uploadId)
    }

    private fun readChunk(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (input.read() < 0) throw IOException("Video is shorter than expected")
                remaining--
            }
        }
    }

    private suspend fun <T> call(block: suspend () -> T): AiResult<T> = try {
        AiResult.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        val reason = if (e.code() == 401 || e.code() == 403) "check your API key" else e.message()
        AiResult.Failure(FailureReason.SERVER, "Server error ${e.code()}: $reason")
    } catch (e: IOException) {
        AiResult.Failure(FailureReason.NETWORK, "Network error: ${e.message ?: e.javaClass.simpleName}")
    } catch (e: SerializationException) {
        AiResult.Failure(FailureReason.SERVER, "The server sent a response the app does not understand.")
    } catch (e: Exception) {
        AiResult.Failure(FailureReason.UNKNOWN, e.message ?: e.javaClass.simpleName)
    }

    companion object {
        const val CHUNK_SIZE = 8 * 1024 * 1024 // 8 MB
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val JSON_TYPE = "application/json".toMediaType()

        /** Normalises the URL and builds the client. Throws IllegalArgumentException if invalid. */
        fun create(settings: ServerSettings, json: Json): RemoteAiService {
            var base = settings.serverUrl.trim()
            if (!base.startsWith("http://") && !base.startsWith("https://")) base = "https://$base"
            if (!base.endsWith("/")) base += "/"

            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val builder = chain.request().newBuilder()
                    if (settings.apiKey.isNotBlank()) {
                        builder.header("Authorization", "Bearer ${settings.apiKey}")
                    }
                    builder.header("X-Client", "PGRecap-Android")
                    chain.proceed(builder.build())
                }
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(base)
                .client(client)
                .addConverterFactory(json.asConverterFactory(JSON_TYPE))
                .build()

            return RemoteAiService(retrofit.create(AiApi::class.java))
        }
    }
}
