package com.framelock.app.ar.gl

internal enum class EdgeCue { LEFT, RIGHT, UP, DOWN }

// Clip coordinates before division. Behind the viewer, turn toward the nearer side.
internal fun edgeCue(x:Float,y:Float,w:Float):EdgeCue? {
    if (!x.isFinite() || !y.isFinite() || !w.isFinite()) return null
    if (w<=0f) return if(x<0) EdgeCue.LEFT else EdgeCue.RIGHT
    if (maxOf(kotlin.math.abs(x),kotlin.math.abs(y))<=w) return null
    return if(kotlin.math.abs(x)>=kotlin.math.abs(y)) {
        if(x<0) EdgeCue.LEFT else EdgeCue.RIGHT
    } else if(y<0) EdgeCue.DOWN else EdgeCue.UP
}

internal enum class VisualState { PREPARING, TRACKING_UNAVAILABLE, POSITION, ANGLE, FRAMING, EVIDENCE_MISSING, READY }
internal data class VisualCue(val state:VisualState,val message:String)

internal fun visualCue(tracked:Boolean,error:DockError?,compositionRequired:Boolean,compositionAligned:Boolean?,
                       routeCue:String?=null):VisualCue {
    if(!tracked) return VisualCue(VisualState.TRACKING_UNAVAILABLE,"Tracking unavailable")
    if(error==null) return VisualCue(VisualState.PREPARING,"Confirm your starting position")
    val positionError=error.local.length()
    if(positionError>.08) return VisualCue(VisualState.POSITION,routeCue ?: error.correction())
    if(error.angleRad>Math.toRadians(3.0)) return VisualCue(VisualState.ANGLE,error.correction())
    if(compositionRequired && compositionAligned==false) return VisualCue(VisualState.FRAMING,"Adjust framing to match the outline")
    if(compositionRequired && compositionAligned==null) return VisualCue(VisualState.EVIDENCE_MISSING,"Find the subject in the frame")
    if(!error.verified) return VisualCue(VisualState.EVIDENCE_MISSING,"Close to target")
    return VisualCue(VisualState.READY,"Ready to capture")
}

/** Immediate loss of tracking, otherwise require a correction to persist before replacing the visible cue. */
internal class GuidanceArbiter(private val dwellMs:Long=300) {
    private var selected:VisualCue?=null
    private var pending:VisualCue?=null
    private var pendingSince=0L

    fun reset() { selected=null; pending=null }

    fun update(candidate:VisualCue,timeMs:Long):VisualCue {
        val previous=selected
        if(previous==null || candidate.state==VisualState.TRACKING_UNAVAILABLE || previous.state==VisualState.TRACKING_UNAVAILABLE ||
            (previous.state==VisualState.READY && candidate.state!=VisualState.READY)) {
            selected=candidate; pending=null
            return candidate
        }
        if(candidate==previous) { pending=null; return previous }
        if(candidate!=pending || timeMs<pendingSince) {
            pending=candidate
            pendingSince=timeMs
        }
        if(timeMs-pendingSince>=dwellMs) {
            selected=candidate
            pending=null
        }
        return selected ?: candidate
    }
}
