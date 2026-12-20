package com.framelock.app.memory

import com.framelock.core.model.FrameMemory
import com.framelock.core.model.FrameSubject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

internal class FrameStore(private val directory: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private fun base(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, id)
    }
    fun image(id: String) = File(base(id), "reference.jpg")

    @Synchronized fun save(memory: FrameMemory, jpeg: ByteArray) {
        require(memory.version == 1 && memory.width > 0 && memory.height > 0 && jpeg.isNotEmpty())
        check(directory.isDirectory || directory.mkdirs())
        check(java.nio.file.Files.getFileStore(directory.toPath()).usableSpace > jpeg.size + 32L * 1024 * 1024) { "Free up storage before locking a frame." }
        val folder = base(memory.id)
        check(folder.mkdir()) { "Reference already exists" }
        image(memory.id).outputStream().use { stream ->
            stream.write(jpeg)
            stream.fd.sync()
        }
        write(memory)
    }

    private fun write(memory: FrameMemory) {
        val tmp = File(base(memory.id), "metadata.tmp")
        tmp.outputStream().use { stream ->
            stream.write(json.encodeToString(memory).toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        java.nio.file.Files.move(tmp.toPath(), File(base(memory.id), "metadata.json").toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    @Synchronized fun list(): List<FrameMemory> = directory.listFiles().orEmpty().mapNotNull { folder ->
        runCatching {
            val memory = json.decodeFromString<FrameMemory>(File(folder, "metadata.json").readText())
            memory.takeIf { it.version == 1 && it.id == folder.name && it.width > 0 && it.height > 0 &&
                image(it.id).length() > 0 }
        }.getOrNull()
    }.sortedByDescending { it.timestampMs }

    @Synchronized fun rename(memory: FrameMemory, name: String): FrameMemory {
        require(name.isNotBlank())
        check(image(memory.id).isFile)
        return memory.copy(name = name.trim().take(100)).also(::write)
    }

    @Synchronized fun subject(memory: FrameMemory, region: FrameSubject): FrameMemory {
        require(region.valid())
        check(image(memory.id).isFile)
        return memory.copy(subject=region).also(::write)
    }

    @Synchronized fun delete(id: String) {
        val folder = base(id)
        // Remove the metadata first, so an interrupted deletion cannot list a broken reference.
        java.nio.file.Files.deleteIfExists(File(folder, "metadata.json").toPath())
        java.nio.file.Files.deleteIfExists(image(id).toPath())
        java.nio.file.Files.deleteIfExists(File(folder, "metadata.tmp").toPath())
        java.nio.file.Files.deleteIfExists(folder.toPath())
    }
}
