package com.pgrecap.app.data.project

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A video the user imported. The video itself is NOT copied — only its
 * content URI is stored, so 2-hour files never get duplicated or loaded into memory.
 */
@Serializable
data class VideoProject(
    val id: String,
    val title: String,
    val videoUri: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val createdAt: Long
)

class ProjectRepository(context: Context, private val json: Json) {

    private val file = File(context.filesDir, "projects.json")
    private val mutex = Mutex()
    private var loaded = false
    private val serializer = ListSerializer(VideoProject.serializer())

    private val _projects = MutableStateFlow<List<VideoProject>>(emptyList())
    val projects: StateFlow<List<VideoProject>> = _projects.asStateFlow()

    suspend fun load() = mutex.withLock { ensureLoadedLocked() }

    fun observe(id: String): Flow<VideoProject?> =
        projects.map { list -> list.firstOrNull { it.id == id } }

    suspend fun add(project: VideoProject) = mutex.withLock {
        ensureLoadedLocked()
        val updated = listOf(project) + _projects.value
        writeLocked(updated)
    }

    /** Renames a project. A blank title is ignored, so a project never loses its name. */
    suspend fun rename(id: String, title: String) = mutex.withLock {
        ensureLoadedLocked()
        val clean = title.trim()
        if (clean.isEmpty()) return@withLock
        writeLocked(_projects.value.map { if (it.id == id) it.copy(title = clean) else it })
    }

    suspend fun delete(id: String) = mutex.withLock {
        ensureLoadedLocked()
        writeLocked(_projects.value.filterNot { it.id == id })
    }

    private suspend fun ensureLoadedLocked() {
        if (loaded) return
        _projects.value = withContext(Dispatchers.IO) {
            if (!file.exists()) emptyList()
            else runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())
        }
        loaded = true
    }

    private suspend fun writeLocked(list: List<VideoProject>) {
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, list))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
        _projects.value = list
    }
}
