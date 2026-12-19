package com.framelock.app.capture

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
internal data class ProjectShot(val id: String, val type: String, val takes: List<String> = emptyList(),
    val selected: String? = null, val startMs: Long = 0, val endMs: Long? = null)

@Serializable
internal data class FilmProject(val name: String, val shots: List<ProjectShot>) {
    fun update(id: String, change: (ProjectShot) -> ProjectShot) =
        copy(shots = shots.map { if (it.id == id) change(it) else it })
    fun move(index: Int, offset: Int): FilmProject {
        val destination = index + offset
        if (index !in shots.indices || destination !in shots.indices) return this
        val list = shots.toMutableList()
        list.add(destination, list.removeAt(index))
        return copy(shots = list)
    }
}

internal object FilmTemplates {
    val entries = linkedMapOf(
        "Product advertisement" to listOf("wide", "close_up", "dolly_in", "insert", "static"),
        "Travel cinematic" to listOf("wide", "pan", "tracking", "insert", "static"),
        "Portrait story" to listOf("wide", "medium", "close_up", "arc", "static"),
        "Dialogue scene" to listOf("wide", "over_the_shoulder", "over_the_shoulder", "reaction", "static")
    )
    fun create(name: String) = FilmProject(name, entries.getValue(name).mapIndexed { i, type -> ProjectShot("shot-$i", type) })
}

internal class ProjectStore(private val file: File) {
    fun load(): FilmProject? = if (file.exists()) Json.decodeFromString<FilmProject>(file.readText()) else null
    fun save(project: FilmProject) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(Json.encodeToString(FilmProject.serializer(), project))
        check(temp.renameTo(file)) { "Cannot save project" }
    }
}
