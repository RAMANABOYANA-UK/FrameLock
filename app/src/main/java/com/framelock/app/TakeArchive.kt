package com.framelock.app

import java.io.File
import kotlinx.serialization.json.Json

internal class TakeArchive(private val folder: File) {
    private val format = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    @Synchronized
    fun save(take: Take) {
        folder.mkdirs()
        val target = File(folder, "${take.savedAt}.json")
        val temp = File(folder, "${take.savedAt}.tmp")
        temp.writeText(format.encodeToString(Take.serializer(), take))
        check(temp.renameTo(target))
    }
    fun files() = folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.name }
    fun read(file: File) = format.decodeFromString(Take.serializer(), file.readText())
}
