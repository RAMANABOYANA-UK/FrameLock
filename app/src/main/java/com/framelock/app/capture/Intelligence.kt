package com.framelock.app.capture

import kotlin.math.*

internal enum class Lens { WIDE, NORMAL, PORTRAIT, REACH, CLOSE }
internal enum class Profile(val objective: String, val lens: Lens, val motion: Boolean = false,
    val bias: Double = 0.0, val cinema: Boolean = false) {
    PORTRAIT("Natural facial perspective",Lens.PORTRAIT),
    LANDSCAPE("Keep the surroundings",Lens.WIDE,false,-.3),
    SPORTS("Freeze distant movement",Lens.REACH,true),
    ACTION("Follow fast movement",Lens.NORMAL,true),
    PRODUCT("Preserve proportions",Lens.PORTRAIT),
    FOOD("Keep texture in highlights",Lens.NORMAL,false,-.3),
    MACRO("Focus at close range",Lens.CLOSE),
    NIGHT("Steady the phone for longer exposure",Lens.NORMAL),
    ARCHITECTURE("Keep verticals aligned",Lens.WIDE),
    SILHOUETTE("Expose for the bright background",Lens.NORMAL,false,-.7),
    CINEMATIC("Smooth motion cadence",Lens.NORMAL,cinema=true),
    DIALOGUE("Consistent framing across cuts",Lens.PORTRAIT,cinema=true),
    DOLLY("Hold focus through the move",Lens.NORMAL,true,cinema=true),
    ORBIT("Maintain subject distance",Lens.WIDE,true,cinema=true),
    PAN("Rotate smoothly",Lens.NORMAL,true,cinema=true),
    TRACKING("Follow the subject",Lens.NORMAL,true,cinema=true),
    SLOW_MOTION("High speed requires a separate recording mode · regular video only",Lens.NORMAL,true),
    LONG_EXPOSURE("Brace the phone · automatic shutter only",Lens.NORMAL),
    FRAME_MEMORY("Match the original field of view",Lens.NORMAL);

    companion object {
        fun forShot(id: String?, video: Boolean) = when (id) {
            "arc" -> ORBIT
            "push_in","pull_out","dolly_in","dolly_out" -> DOLLY
            "two_shot","over_the_shoulder" -> DIALOGUE
            "wide","extreme_wide" -> LANDSCAPE
            "close_up","medium","extreme_close_up" -> PORTRAIT
            else -> entries.find { it.name.equals(id,true) } ?: if (video) CINEMATIC else PRODUCT
        }
    }
}

internal data class LensInfo(val id: String, val equivalent: Double?, val diopters: Float?, val rear: Boolean, val autofocus: Boolean? = null)

internal fun discoverLens(id: String, widthMm: Float?, focalMm: Float?, focus: Float?, rear: Boolean, afModes: IntArray?): LensInfo {
    val equivalent = if (widthMm != null && focalMm != null && widthMm > 0 && focalMm > 0 &&
        widthMm.isFinite() && focalMm.isFinite()) focalMm * 36.0 / widthMm else null
    // Camera2 OFF and EDOF do not supply an active focus lock.
    return LensInfo(id,equivalent,focus?.takeIf { it.isFinite() && it > 0 },rear,afModes?.any { it in 1..4 })
}

internal fun smartAvailable(gyro: Boolean, analysis: Boolean, lens: LensInfo?, thermal: Int) =
    gyro && analysis && lens?.autofocus == true && thermal < 2
internal fun recommend(profile: Profile, cameras: List<LensInfo>): LensInfo? {
    val choices = cameras.filter { it.rear }
    if (profile.lens == Lens.CLOSE) return choices.filter { (it.diopters ?: 0f)>0f }.maxByOrNull { it.diopters!! }
    val target = when(profile.lens) {
        Lens.WIDE -> 18
        Lens.PORTRAIT -> 55
        Lens.REACH -> 120
        else -> 32
    }
    return choices.filter { it.equivalent != null }.minByOrNull { abs(it.equivalent!!-target) }
}

internal fun compensation(profile: Profile, step: Double?, range: IntRange?, highlights: Double?, center: Double?): Int? {
    if (range == null || step == null || !step.isFinite() || step<=0 || range.isEmpty()) return null
    val correction = when {
        highlights != null && highlights>.1 -> -.33
        center != null && center<.27 && profile in listOf(Profile.PORTRAIT,Profile.FOOD,Profile.PRODUCT) -> .33
        else -> 0.0
    }
    return ((profile.bias+correction)/step).roundToInt().coerceIn(range)
}

internal fun preferredRate(profile: Profile, available: List<Int>): Int? {
    val order = if (profile.cinema) listOf(24,25,30) else listOf(30,25,24)
    return order.firstOrNull { it in available } ?: available.firstOrNull()
}
