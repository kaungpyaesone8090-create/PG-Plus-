package com.pgrecap.app.data.subtitle

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Saves each project's subtitle cues as JSON in app-private storage. */
class SubtitleRepository(context: Context, private val json: Json) {

    private val dir = File(context.filesDir, "subtitles").apply { mkdirs() }
    private val serializer = ListSerializer(SubtitleCue.serializer())

    private fun fileFor(projectId: String) = File(dir, "$projectId.json")

    suspend fun load(projectId: String): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val f = fileFor(projectId)
        if (!f.exists()) emptyList()
        else runCatching { json.decodeFromString(serializer, f.readText()) }.getOrDefault(emptyList())
    }

    suspend fun save(projectId: String, cues: List<SubtitleCue>) = withContext(Dispatchers.IO) {
        fileFor(projectId).writeText(json.encodeToString(serializer, cues))
    }

    suspend fun delete(projectId: String) = withContext(Dispatchers.IO) {
        fileFor(projectId).delete()
    }
}
