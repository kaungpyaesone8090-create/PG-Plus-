package com.pgrecap.app.data.remote

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url

/** Retrofit definition of the AI server endpoints (documented in docs/API.md). */
interface AiApi {

    @GET("v1/health")
    suspend fun health(): ServerHealth

    @POST("v1/translate")
    suspend fun translate(@Body body: TranslateRequest): TranslateResponse

    @GET("v1/youtube/info")
    suspend fun youtubeInfo(@Query("url") url: String): YouTubeInfo

    @GET("v1/voices")
    suspend fun voices(): VoicesResponse

    @POST("v1/tts")
    suspend fun tts(@Body body: TtsRequest): JobStatus

    @POST("v1/tts/dialogue")
    suspend fun dialogue(@Body body: DialogueRequest): JobStatus

    @POST("v1/transcribe")
    suspend fun transcribe(@Body body: TranscribeRequest): JobStatus

    @GET("v1/jobs/{jobId}")
    suspend fun job(@Path("jobId") jobId: String): JobStatus

    @POST("v1/uploads")
    suspend fun createUpload(@Body body: CreateUploadRequest): UploadSession

    @PUT("v1/uploads/{uploadId}/chunks/{index}")
    suspend fun uploadChunk(
        @Path("uploadId") uploadId: String,
        @Path("index") index: Int,
        @Body chunk: RequestBody
    ): Response<Unit>

    @POST("v1/uploads/{uploadId}/complete")
    suspend fun completeUpload(@Path("uploadId") uploadId: String): UploadSession

    /** Downloads a finished job's result (audio or .srt) by absolute resultUrl. */
    @GET
    @Streaming
    suspend fun download(@Url url: String): Response<ResponseBody>
}
