package com.justdraw.wireframe.data

import android.content.Context
import com.justdraw.wireframe.model.Document
import com.justdraw.wireframe.model.GroupInfo
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class ProjectInfo(val id: String, val name: String, val updatedAt: Long)

class ProjectStore(context: Context) {
    private val dir = File(context.filesDir, "projects").apply { mkdirs() }
    private val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun list(): List<ProjectInfo> {
        val files = dir.listFiles { f -> f.isFile && f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching {
                val doc = json.decodeFromString<Document>(f.readText())
                ProjectInfo(f.nameWithoutExtension, doc.name, f.lastModified())
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun load(id: String): Document? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return runCatching { migrate(json.decodeFromString<Document>(f.readText())) }.getOrNull()
    }

    /** В старых файлах у фигур мог быть group без описания группы. Создаём недостающие. */
    private fun migrate(doc: Document): Document = doc.copy(
        pages = doc.pages.map { page ->
            val existing = page.groups.mapTo(HashSet()) { it.id }
            val missing = page.shapes.mapNotNull { it.group }.distinct().filterNot { it in existing }
            if (missing.isEmpty()) {
                page
            } else {
                var n = page.groups.size
                page.copy(
                    groups = page.groups + missing.map {
                        n++
                        GroupInfo(id = it, name = "Группа $n")
                    }
                )
            }
        }
    )

    fun save(id: String, doc: Document) {
        val f = File(dir, "$id.json")
        val tmp = File(dir, "$id.tmp")
        tmp.writeText(json.encodeToString(Document.serializer(), doc))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }

    fun newId(): String = UUID.randomUUID().toString()

    fun deleteImage(name: String) {
        File(imagesDir, name).delete()
    }
}
