package com.framelock.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Subject(
    val id: String,
    val name: String,
    val position: Vec2,
    val heightM: Double? = null,
    val isSeated: Boolean? = null
)

@Serializable
data class SceneSetup(
    val subjects: List<Subject>,
    val axes: List<ActionAxis> = emptyList()
) {
    val isSingleSubject: Boolean
        get() = subjects.size == 1 && axes.all { it == NoAxis }

    fun dialoguePair(): ActorSetup? {
        val axis = axes.firstOrNull() as? DialogueAxis ?: return null
        val a = subjects.singleOrNull { it.id == axis.subjectA } ?: return null
        val b = subjects.singleOrNull { it.id == axis.subjectB } ?: return null
        return ActorSetup(a.name, a.position, b.name, b.position)
    }
}

/** Axis endpoints reference subject IDs so position updates belong to the scene alone. */
@Serializable
sealed interface ActionAxis

@Serializable
@SerialName("dialogue")
data class DialogueAxis(val subjectA: String, val subjectB: String) : ActionAxis

/** Heading follows camera yaw: zero along -Z, positive toward +X. */
@Serializable
@SerialName("motion")
data class MotionAxis(val subject: String, val headingRad: Double) : ActionAxis

@Serializable
@SerialName("group")
data class GroupAxis(
    val mainA: String,
    val mainB: String,
    val others: List<String> = emptyList()
) : ActionAxis

@Serializable
@SerialName("none")
data object NoAxis : ActionAxis
