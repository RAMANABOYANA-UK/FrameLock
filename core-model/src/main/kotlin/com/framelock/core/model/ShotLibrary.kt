package com.framelock.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
enum class ShotCategory { SIZE, ANGLE, FRAMING, MOVEMENT, COMPOSITION, SPECIAL }

@Serializable
enum class GuidanceLevel { LIVE, FRAMING_GUIDE, REFERENCE }

@Serializable
data class ShotType(
    val id: String,
    val name: String,
    val category: ShotCategory,
    val description: String,
    val howToShoot: List<String>,
    val guidanceLevel: GuidanceLevel,
    val rules: List<String>,
    val defaults: ShotPlan
)

object ShotLibrary {
    @Volatile private var suppliedIndex: Map<String, ShotType>? = null
    private val byId get() = suppliedIndex ?: classpathIndex

    private val classpathIndex: Map<String, ShotType> by lazy {
        val stream = checkNotNull(ShotLibrary::class.java.getResourceAsStream("/shot_library.json")) {
            "Missing shot_library.json"
        }
        stream.bufferedReader().use { parseIndex(it.readText()) }
    }

    /** Validate the supplied library and use it for subsequent load() and ID lookups. */
    fun fromJson(json: String): List<ShotType> {
        val index = parseIndex(json)
        suppliedIndex = index
        return index.values.toList()
    }

    private fun parseIndex(json: String): Map<String, ShotType> {
        val entries = Json.decodeFromString<List<ShotType>>(json)
        val index = entries.associateBy { it.id }
        require(index.size == entries.size) { "Duplicate shot type ID" }
        for (entry in entries) {
            require(entry.id.isNotBlank() && entry.defaults.shotTypeId == entry.id)
            require(entry.name.isNotBlank() && entry.description.isNotBlank())
            require(entry.howToShoot.size in 3..5 && entry.howToShoot.none { it.isBlank() })
            require((entry.guidanceLevel == GuidanceLevel.LIVE) == entry.rules.isNotEmpty()) {
                "Only live entries should specify sensor rules: ${entry.id}"
            }
        }
        return index
    }

    fun load(): List<ShotType> = byId.values.toList()
    operator fun get(id: String): ShotType? = byId[id]
}
