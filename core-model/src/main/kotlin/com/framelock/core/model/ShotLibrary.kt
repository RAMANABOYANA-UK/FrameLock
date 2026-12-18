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
    private val byId: Map<String, ShotType> by lazy {
        val stream = checkNotNull(ShotLibrary::class.java.getResourceAsStream("/shot_library.json")) {
            "Missing shot_library.json"
        }
        val entries = stream.bufferedReader().use { Json.decodeFromString<List<ShotType>>(it.readText()) }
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
        index
    }

    fun load(): List<ShotType> = byId.values.toList()
    operator fun get(id: String): ShotType? = byId[id]
}
