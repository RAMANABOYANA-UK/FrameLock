package com.framelock.app.capture

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun File.writeAtomic(value: String) {
    val temp = File(parentFile, "$name.tmp")
    temp.outputStream().use {
        it.write(value.toByteArray())
        it.fd.sync()
    }
    Files.move(temp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal enum class Decision { UNDECIDED, KEEP, REJECT }

@Serializable
internal data class ClipRecord(
    val id: String,
    val fileName: String,
    val capturedMs: Long,
    val bytes: Long,
    val takeId: String = id,
    val sceneId: String? = null,
    val shotNumber: Int? = null,
    val verification: String = "No recorded spatial evidence",
    val decision: Decision = Decision.UNDECIDED,
    val gallery: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val hasAudio: Boolean? = null,
    val captureDetails: CaptureDetails? = null
)

internal object ClipRecords {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun sidecar(file: File) = File(file.parentFile, file.name + ".clip.json")

    @Synchronized fun read(file: File): ClipRecord {
        val scene = CaptureSceneContext.read(file)
        val saved = runCatching {
            json.decodeFromString(ClipRecord.serializer(), sidecar(file).readText())
        }.getOrNull()?.takeIf { it.fileName == file.name && it.id == file.nameWithoutExtension }
        return (saved ?: ClipRecord(file.nameWithoutExtension, file.name,
            file.name.substringBefore('-').toLongOrNull() ?: file.lastModified(), file.length()))
            .copy(sceneId = scene?.sceneId, shotNumber = scene?.shot?.shotNumber,
                verification = "No recorded spatial evidence")
    }

    @Synchronized fun update(file: File, change: (ClipRecord) -> ClipRecord): ClipRecord {
        require(file.isFile)
        val next = change(read(file))
        sidecar(file).writeAtomic(json.encodeToString(ClipRecord.serializer(), next))
        return next
    }

    @Synchronized fun removeLocal(root: File, file: File) {
        require(file.parentFile == File(root, "captures") && file.extension in setOf("mp4","jpg"))
        val folder = File(root, "projects")
        val projects = if (folder.exists()) checkNotNull(folder.listFiles()).toList() else emptyList()
        for (project in projects + File(root,"film-project.json")) {
            if (!project.isFile || project.extension != "json") continue
            val shots = checkNotNull(ProjectStore(project).load()).shots
            check(shots.none { file.name in it.takes || file.name == it.selected }) {
                "This take belongs to a film project"
            }
        }
        check(file.delete())
        sidecar(file).delete()
        File(file.parentFile, file.name + ".scene.json").delete()
    }
}
