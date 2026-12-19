package com.framelock.app.ar.gl

import kotlin.math.*

internal data class Vector3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(v: Vector3) = Vector3(x+v.x,y+v.y,z+v.z)
    operator fun minus(v: Vector3) = Vector3(x-v.x,y-v.y,z-v.z)
    operator fun times(s: Double) = Vector3(x*s,y*s,z*s)
    fun dot(v: Vector3) = x*v.x+y*v.y+z*v.z
    fun cross(v: Vector3) = Vector3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x)
    fun length() = sqrt(dot(this))
    fun unit(): Vector3? = length().takeIf { it.isFinite() && it>1e-8 }?.let { this*(1/it) }
}

/** Hamilton quaternion, camera-local coordinates to world, +Y up and optical axis -Z. */
internal data class Quaternion(val x: Double,val y: Double,val z: Double,val w: Double) {
    fun normalized(): Quaternion {
        val n=sqrt(x*x+y*y+z*z+w*w)
        require(n.isFinite() && n>1e-8)
        return Quaternion(x/n,y/n,z/n,w/n)
    }
    fun inverse() = normalized().let { Quaternion(-it.x,-it.y,-it.z,it.w) }
    operator fun times(q: Quaternion) = Quaternion(
        w*q.x+x*q.w+y*q.z-z*q.y, w*q.y-x*q.z+y*q.w+z*q.x,
        w*q.z+x*q.y-y*q.x+z*q.w, w*q.w-x*q.x-y*q.y-z*q.z)
    fun rotate(v: Vector3): Vector3 {
        val q=normalized()
        val p=q*Quaternion(v.x,v.y,v.z,0.0)*q.inverse()
        return Vector3(p.x,p.y,p.z)
    }
    fun angle() = 2*acos(abs(normalized().w).coerceIn(0.0,1.0))
    fun interpolate(other: Quaternion,t: Double): Quaternion {
        val a=normalized()
        var b=other.normalized()
        var dot=a.x*b.x+a.y*b.y+a.z*b.z+a.w*b.w
        if(dot<0) { b=Quaternion(-b.x,-b.y,-b.z,-b.w); dot=-dot }
        val theta=acos(dot.coerceIn(-1.0,1.0))
        val left=if(theta<1e-5) 1-t else sin((1-t)*theta)/sin(theta)
        val right=if(theta<1e-5) t else sin(t*theta)/sin(theta)
        return Quaternion(a.x*left+b.x*right,a.y*left+b.y*right,a.z*left+b.z*right,a.w*left+b.w*right).normalized()
    }
    companion object {
        val IDENTITY=Quaternion(0.0,0.0,0.0,1.0)
        fun axis(axis: Vector3, angle: Double): Quaternion {
            val v=axis.unit() ?: return IDENTITY
            return Quaternion(v.x*sin(angle/2),v.y*sin(angle/2),v.z*sin(angle/2),cos(angle/2))
        }
        fun camera(yaw: Double,pitch: Double,roll: Double=0.0) =
            axis(Vector3(0.0,1.0,0.0),-yaw)*axis(Vector3(1.0,0.0,0.0),pitch)*axis(Vector3(0.0,0.0,1.0),roll)
    }
}

internal enum class PoseOrigin { TARGET, ARCORE, PREDICTED }
internal data class Pose6(val position: Vector3,val rotation: Quaternion,val timestampNs: Long=0,
    val frame: String="",val tracked:Boolean=true,val uncertaintyM:Double?=null,val uncertaintyRad:Double?=null,
    val source:PoseOrigin=PoseOrigin.TARGET) {
    fun local(v: Vector3) = rotation.inverse().rotate(v-position)
    fun world(v: Vector3) = position+rotation.rotate(v)
    fun relative(current: Pose6) = Pose6(local(current.position),rotation.inverse()*current.rotation,
        current.timestampNs,current.frame,tracked && current.tracked && frame==current.frame)
}

internal fun GuidePose.spatial(roll: Double=0.0)=Pose6(Vector3(x,y,z),Quaternion.camera(yaw,pitch,roll))
internal fun Vector3.floorPoint()=FloorPoint(com.framelock.core.model.Vec2(x,z),y.toFloat())
internal fun FloorPoint.vector()=Vector3(position.x,y.toDouble(),position.z)
internal fun lookAt(from: Vector3, to: Vector3, roll:Double=0.0):Quaternion? {
    val direction=(to-from).unit() ?: return null
    val horizontal=hypot(direction.x,direction.z)
    if(horizontal<1e-6) return null
    return Quaternion.camera(atan2(direction.x,-direction.z),atan2(direction.y,horizontal),roll)
}

internal data class SceneBasis(val origin: Vector3,val right: Vector3,val up: Vector3,val back: Vector3) {
    fun local(world: Vector3): Vector3 {
        val offset=world-origin
        return Vector3(offset.dot(right),offset.dot(up),offset.dot(back))
    }
    fun world(point: Vector3)=origin+right*point.x+up*point.y+back*point.z
    companion object {
        fun fromActors(a:Vector3,b:Vector3,gravityUp:Vector3=Vector3(0.0,1.0,0.0)):SceneBasis? {
            val up=gravityUp.unit() ?: return null
            val delta=b-a
            val right=(delta-up*delta.dot(up)).unit() ?: return null
            return SceneBasis((a+b)*.5,right,up,right.cross(up))
        }
        fun fromSubject(subject:Vector3,orientation:Quaternion):SceneBasis? {
            val forward=orientation.rotate(Vector3(0.0,0.0,-1.0))
            val up=Vector3(0.0,1.0,0.0)
            val horizontal=Vector3(forward.x,0.0,forward.z).unit() ?: return null
            val right=horizontal.cross(up)
            return SceneBasis(subject,right,up,right.cross(up))
        }
    }
}

internal data class Calibration(val fx:Double,val fy:Double,val cx:Double,val cy:Double,val width:Int,val height:Int) {
    init { require(fx>0 && fy>0 && width>0 && height>0) }
    fun project(v:Vector3):Pair<Double,Double>? = if(v.z>=-1e-6) null else
        (cx+fx*v.x/-v.z) to (cy-fy*v.y/-v.z)
    fun unproject(x:Double,y:Double,depth:Double):Vector3? = if(depth<=0 || !depth.isFinite()) null else
        Vector3((x-cx)*depth/fx,(cy-y)*depth/fy,-depth)
    fun verticalFov()=atan(cy/fy)+atan((height-cy)/fy)
}

internal data class DockError(val local:Vector3,val angleRad:Double,val verified:Boolean,
    val yawRad:Double=0.0,val pitchRad:Double=0.0,val rollRad:Double=0.0) {
    fun correction():String {
        val (x,y,z)=local
        return when {
            abs(x)>=max(abs(y),abs(z)) && abs(x)>.08 -> if(x>0) "Move left" else "Move right"
            abs(y)>=abs(z) && abs(y)>.08 -> if(y>0) "Lower your phone" else "Raise your phone"
            abs(z)>.08 -> if(z>0) "Move forward if clear" else "Check behind before stepping back"
            angleRad>Math.toRadians(3.0) -> when {
                abs(yawRad)>=max(abs(pitchRad),abs(rollRad)) -> if(yawRad>0) "Turn left" else "Turn right"
                abs(pitchRad)>=abs(rollRad) -> if(pitchRad>0) "Tilt downward" else "Tilt upward"
                else -> "Straighten your phone"
            }
            else -> "Close to target · precision unverified"
        }
    }
}

internal fun dockError(target:Pose6,current:Pose6):DockError? {
    val relative=target.relative(current)
    if(!relative.tracked) return null
    val position=relative.position.length()
    val angle=relative.rotation.angle()
    val verified=current.source!=PoseOrigin.PREDICTED &&
        current.uncertaintyM?.let { it>=0 && position+it<=.08 }==true &&
        current.uncertaintyRad?.let { it>=0 && angle+it<=Math.toRadians(1.0) }==true
    val forward=relative.rotation.rotate(Vector3(0.0,0.0,-1.0))
    val yaw=atan2(forward.x,-forward.z)
    val pitch=atan2(forward.y,hypot(forward.x,forward.z))
    val residual=Quaternion.camera(yaw,pitch).inverse()*relative.rotation
    val up=residual.rotate(Vector3(0.0,1.0,0.0))
    return DockError(relative.position,angle,verified,yaw,pitch,atan2(-up.x,up.y))
}

internal enum class PrecisionProfile { SPATIAL_DEPTH, SPATIAL, ORIENTATION, STANDARD }
internal fun precisionProfile(tracked:Boolean,anchor:Boolean,depth:Boolean,gyro:Boolean)=when {
    tracked && anchor && depth -> PrecisionProfile.SPATIAL_DEPTH
    tracked && anchor -> PrecisionProfile.SPATIAL
    gyro -> PrecisionProfile.ORIENTATION
    else -> PrecisionProfile.STANDARD
}

internal enum class RigReadiness { TRACKING_DEGRADED, POSITION, ORIENTATION, COMPOSITION, EVIDENCE_MISSING, READY }
internal fun rigReadiness(error:DockError?,compositionRequired:Boolean,compositionAligned:Boolean?):RigReadiness = when {
    error==null -> RigReadiness.TRACKING_DEGRADED
    error.local.length()>.08 -> RigReadiness.POSITION
    error.angleRad>Math.toRadians(1.0) -> RigReadiness.ORIENTATION
    compositionRequired && compositionAligned==false -> RigReadiness.COMPOSITION
    !error.verified || (compositionRequired && compositionAligned==null) -> RigReadiness.EVIDENCE_MISSING
    else -> RigReadiness.READY
}

/** Bounded rotational extrapolation in camera-local axes. Caller must supply calibrated, aligned gyro samples. */
internal fun predictRotation(pose:Pose6,omega:Vector3,sampleNs:Long,targetNs:Long):Quaternion? {
    val dt=(targetNs-pose.timestampNs)/1e9
    if(!pose.tracked || dt !in 0.0..0.025 || abs(sampleNs-pose.timestampNs)>10_000_000L) return null
    return (pose.rotation*Quaternion.axis(omega,omega.length()*dt)).normalized()
}

internal data class Segment3(val a:Vector3,val b:Vector3)

/** Frustum corners use the active display projection, including asymmetric principal point. */
internal fun dockGeometry(target:Pose6,projection:FloatArray):List<Segment3> {
    if(projection.size!=16 || projection[0]<=0 || projection[5]<=0) return emptyList()
    val result=mutableListOf<Segment3>()
    fun connect(a:Vector3,b:Vector3) { result.add(Segment3(target.world(a),target.world(b))) }
    fun ring(depth:Double, scale:Double):List<Vector3> = listOf(-1.0 to -1.0,1.0 to -1.0,1.0 to 1.0,-1.0 to 1.0).map { (x,y) ->
        Vector3((x*scale+projection[8])*depth/projection[0],
            (y*scale+projection[9])*depth/projection[5],-depth)
    }
    val rings=listOf(ring(.2,.55),ring(.45,.72),ring(.85,1.0))
    for(r in rings) for(i in r.indices) connect(r[i],r[(i+1)%r.size])
    for(i in 0..3) connect(rings.first()[i],rings.last()[i])
    connect(Vector3(0.0,0.0,0.0),Vector3(0.0,0.0,-1.15))
    val phone=listOf(Vector3(-.045,-.085,0.0),Vector3(.045,-.085,0.0),Vector3(.045,.085,0.0),Vector3(-.045,.085,0.0))
    for(i in phone.indices) connect(phone[i],phone[(i+1)%phone.size])
    return result
}
