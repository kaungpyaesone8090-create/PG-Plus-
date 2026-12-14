package com.pgrecap.app.data.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VideoInfo(
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int
)

/** Reads name, size, duration and resolution without loading the video into memory. */
class VideoMetadataReader(private val context: Context) {

    /**
     * One small frame from the video, for the blurred-background preview.
     * Deliberately tiny: scaling a 40px image back up is a cheap blur that
     * works on every Android version, unlike Modifier.blur which needs API 31.
     */
    suspend fun smallFrame(uri: Uri, atMs: Long = 1_000): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val full = retriever.getFrameAtTime(atMs * 1000) ?: return@withContext null
            val width = 40
            val height = (width * full.height / full.width.toFloat()).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(full, width, height, true).also {
                if (it !== full) full.recycle()
            }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun read(uri: Uri): VideoInfo = withContext(Dispatchers.IO) {
        var name = "Video"
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            VideoInfo(name, size, duration, width, height)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
