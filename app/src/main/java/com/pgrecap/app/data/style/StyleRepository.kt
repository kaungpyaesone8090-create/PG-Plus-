package com.pgrecap.app.data.style

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Saves each project's frame and subtitle style in app-private storage. */
class StyleRepository(context: Context, private val json: Json) {

    private val dir = File(context.filesDir, "styles").apply { mkdirs() }

    private fun fileFor(projectId: String) = File(dir, "$projectId.json")

    suspend fun load(projectId: String): ProjectStyle = withContext(Dispatchers.IO) {
        val f = fileFor(projectId)
        if (!f.exists()) ProjectStyle()
        else runCatching { json.decodeFromString(ProjectStyle.serializer(), f.readText()) }
            .getOrDefault(ProjectStyle())
    }

    suspend fun save(projectId: String, style: ProjectStyle) = withContext(Dispatchers.IO) {
        val target = fileFor(projectId)
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(json.encodeToString(ProjectStyle.serializer(), style))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
    }

    suspend fun delete(projectId: String) = withContext(Dispatchers.IO) {
        fileFor(projectId).delete()
    }
}
