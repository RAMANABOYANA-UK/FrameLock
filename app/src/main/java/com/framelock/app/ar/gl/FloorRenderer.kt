package com.framelock.app.ar.gl

import android.opengl.GLES20.*
import android.opengl.Matrix
import com.framelock.core.model.LegalSide
import com.framelock.core.model.Vec2
import com.google.ar.core.Camera
import com.framelock.app.ar.measuredPose6
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class FloorRenderer {
    private val depth = DepthMask()
    private val view = FloatArray(16)
    private val projection = FloatArray(16)
    private val identity=FloatArray(16).apply { Matrix.setIdentityM(this,0) }
    private val clip=FloatArray(4)
    private val vp = FloatArray(16)
    private val vertices = ByteBuffer.allocateDirect(4 * 5 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var program = 0
    private var matrix = 0
    private var tint = 0
    private var style = 0
    private lateinit var uniforms: Map<String,Int>

    fun create(shader: (Int, String) -> Int) {
        depth.create()
        program = glCreateProgram()
        for ((type, source) in listOf(GL_VERTEX_SHADER to FLOOR_VERTEX, GL_FRAGMENT_SHADER to FLOOR_FRAGMENT)) {
            val id = shader(type, source)
            glAttachShader(program, id)
            glDeleteShader(id)
        }
        glBindAttribLocation(program, 0, "world")
        glBindAttribLocation(program, 1, "local")
        glLinkProgram(program)
        val status = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { glGetProgramInfoLog(program) }
        uniforms = listOf("rawDepth","occlusion","viewport","origin","rightAxis","upAxis")
            .associateWith { glGetUniformLocation(program,it) }
        matrix = glGetUniformLocation(program, "viewProjection")
        tint = glGetUniformLocation(program, "tint")
        style = glGetUniformLocation(program, "style")
    }

    fun draw(frame: com.google.ar.core.Frame, width: Int, height: Int, uv: java.nio.FloatBuffer, depthEnabled: Boolean, anchors: FloorAnchors?, target: Vec2?, legal: LegalSide?, route: Route?,
        lightMarks: List<com.framelock.app.vision.SpatialLightMark> = emptyList(),placements:List<PlacementShape> = emptyList()) {
        val camera = frame.camera
        val a=anchors?.a
        val b=anchors?.b
        val pose = camera.pose
        val axis = if(a!=null && b!=null) floorAxis(a,b,Vec2(pose.tx().toDouble(),pose.tz().toDouble()),legal) else null
        camera.getViewMatrix(view, 0)
        camera.getProjectionMatrix(projection, 0, 0.1f, 30f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
        glUseProgram(program)
        glUniform1i(uniforms.getValue("rawDepth"),1)
        glUniform1i(uniforms.getValue("occlusion"),if (depth.update(frame,depthEnabled)) 1 else 0)
        glUniform2f(uniforms.getValue("viewport"),width.toFloat(),height.toFloat())
        glUniform2f(uniforms.getValue("origin"),uv[0],uv[1])
        glUniform2f(uniforms.getValue("rightAxis"),uv[2]-uv[0],uv[3]-uv[1])
        glUniform2f(uniforms.getValue("upAxis"),uv[4]-uv[0],uv[5]-uv[1])
        glUniformMatrix4fv(matrix, 1, false, vp, 0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glEnableVertexAttribArray(0)
        glEnableVertexAttribArray(1)
        try {
            route?.let {
                if(a!=null) drawRoute(it,a.y)
                val targetPose = it.rig ?: it.goal.spatial()
                frame.measuredPose6(targetPose.frame)?.let { measured -> drawDock(targetPose,measured,it.subjectTarget) }
            }
            if (axis != null) {
                if (axis.noGo != null && axis.fade > 0f) {
                    quad(axis.noGo, 0, 1f, 0.06f, 0.09f, 0.38f * axis.fade)
                    if(a!=null && b!=null) quad(FloorQuad(a,b,a.copy(y=a.y+1.6f),b.copy(y=b.y+1.6f)),0,
                        1f,.08f,.12f,.10f*axis.fade)
                }
                quad(axis.glow, 1, 0f, 0.85f, 1f, 0.65f)
                quad(axis.strip, 0, 0.65f, 1f, 1f, 0.76f)
            }
            if(a!=null) quad(square(a, 0.22), 2, 0.1f, 0.9f, 1f, 0.95f)
            if (b != null) quad(square(b, 0.22), 2, 1f, 0.73f, 0.18f, 0.95f)
            val eye=Vector3(pose.tx().toDouble(),pose.ty().toDouble(),pose.tz().toDouble())
            for((anchor,shape) in listOfNotNull(a,b).zip(placements)) {
                placementGeometry(anchor,shape,eye).forEach { segment ->
                    line(segment.a.floorPoint(),segment.b.floorPoint(),done=true)
                }
            }
            if (target != null && a!=null) {
                val floor = if (b == null) a.y else (a.y + b.y) / 2f
                quad(square(FloorPoint(target, floor), 0.32), 3, 0.35f, 1f, 0.54f, 0.95f)
            }
            for(mark in lightMarks) drawLightMark(mark)
            route?.let {
                val goal=(it.rig ?: it.goal.spatial()).position
                if ((goal-eye).length() >= .40) drawEdgeCue(goal,width,height)
            }
        } finally {
            glDisable(GL_BLEND)
            glDisableVertexAttribArray(0)
            glDisableVertexAttribArray(1)
        }
    }

    // Last pass in clip space. The next frame restores the camera matrix and depth mask.
    private fun drawEdgeCue(goal:Vector3,width:Int,height:Int) {
        if(width<=0 || height<=0) return
        Matrix.multiplyMV(clip,0,vp,0,floatArrayOf(goal.x.toFloat(),goal.y.toFloat(),goal.z.toFloat(),1f),0)
        val direction=edgeCue(clip[0],clip[1],clip[3]) ?: return
        val dx=when(direction) { EdgeCue.LEFT -> -1; EdgeCue.RIGHT -> 1; else -> 0 }
        val dy=when(direction) { EdgeCue.DOWN -> -1; EdgeCue.UP -> 1; else -> 0 }
        val size=minOf(width,height)*.07
        fun point(back:Int,side:Int)=FloorPoint(Vec2(dx*.84+(-dx*back+dy*side)*size/width,0.0),
            (dy*.55+(-dy*back+dx*side)*size/height).toFloat())
        glUniformMatrix4fv(matrix,1,false,identity,0)
        glUniform1i(uniforms.getValue("occlusion"),0)
        deviation=true
        val tip=point(0,0)
        line(point(1,-1),tip)
        line(point(1,1),tip)
        line(point(2,0),tip)
        deviation=false
    }

    private fun drawLightMark(mark:com.framelock.app.vision.SpatialLightMark) {
        val center=mark.pose.point()
        val color=when {
            mark.preferred -> floatArrayOf(.81f,1f,.21f)
            mark.clipped || mark.dark -> floatArrayOf(1f,.63f,.12f)
            else -> floatArrayOf(.65f,.9f,1f)
        }
        // Ring is at the measured optical center, without inventing a floor location.
        quad(square(center,.13),2,color[0],color[1],color[2],.9f)
        matched=mark.preferred
        deviation=mark.clipped || mark.dark
        actual=false
        val aim=mark.pose.forward(.35*kotlin.math.cos(mark.pose.pitch))
            .copy(y=mark.pose.y+.35*kotlin.math.sin(mark.pose.pitch))
        line(center,aim.point())
        matched=false
        deviation=false
    }

    private var deviation=false
    private var actual=false
    private var matched=false
    private fun drawDock(target:Pose6,current:Pose6,subject:Vector3?) {
        val error=dockError(target.copy(frame="render"),current.copy(frame="render")) ?: return
        deviation=error.local.length()>.08 || error.angleRad>Math.toRadians(3.0)
        matched=error.verified
        actual=false
        // Keep the collar visible when the optical center falls inside the near plane.
        for(segment in dockGeometry(target,projection)) {
            line(segment.a.floorPoint(),segment.b.floorPoint())
        }
        // Connect measured and intended optical centers. No pose is snapped to the target.
        actual=true
        line(current.position.floorPoint(),target.position.floorPoint())
        actual=false
        subject?.let { line(target.position.floorPoint(),it.floorPoint()) }
        deviation=false
        matched=false
    }
    private fun line(a: FloorPoint, b: FloorPoint, done: Boolean = false) {
        vertices.clear()
        vertex(a,0f,0f)
        vertex(b,0f,0f)
        vertices.position(0)
        glVertexAttribPointer(0,3,GL_FLOAT,false,20,vertices)
        vertices.position(3)
        glVertexAttribPointer(1,2,GL_FLOAT,false,20,vertices)
        glUniform1i(style,0)
        when {
            actual -> glUniform4f(tint,1f,.64f,.15f,.97f)
            deviation -> glUniform4f(tint,1f,.29f,.19f,.95f)
            matched -> glUniform4f(tint,.81f,1f,.21f,1f)
            done -> glUniform4f(tint,.55f,.71f,.84f,.7f)
            else -> glUniform4f(tint,1f,1f,1f,.91f)
        }
        glLineWidth(4f)
        glDrawArrays(GL_LINES,0,2)
    }

    private fun drawRoute(route: Route, floor: Float) {
        deviation=route.deviating
        matched=route.aligned
        val points = route.path
        drawTunnel(route)
        val base=points.first().point().copy(y=floor)
        val phase=((System.nanoTime()/85000000L)%6).toInt()
        for(n in -2..2) {
            line(base.shifted(n*.25,-.5),base.shifted(n*.25,.5),true)
            line(base.shifted(-.5,n*.25),base.shifted(.5,n*.25),true)
        }
        actual=true
        var prior:FloorPoint?=null
        for(p in route.traveled) {
            val v=p.point().copy(y=floor+.025f)
            prior?.let { line(it,v) }
            prior=v
        }
        prior?.let {
            quad(square(it,.10),2,1f,.64f,.15f,.97f)
            route.pivot?.let { center -> line(it,FloorPoint(center,floor)) }
        }
        actual=false
        val end = route.goal
        route.sightLine.forEachIndexed { i, point ->
            val done = i <= route.progress * route.sightLine.lastIndex
            if (i > 0) line(route.sightLine[i-1].point(), point.point(), done)
            if (i % 6 == 0) {
                val dx = .065 * kotlin.math.cos(point.yaw)
                val dz = .065 * kotlin.math.sin(point.yaw)
                line(point.point().shifted(-dx,-dz),point.point().shifted(dx,dz),done)
            }
        }
        quad(square(points.first().point().copy(y=floor),.19),2,1f,.97f,.89f,.9f)
        quad(square(end.point().copy(y=floor),.25),3,1f,.68f,.18f,.95f)
        for (i in 1..points.lastIndex) {
            val a = points[i-1].point()
            val b = points[i].point()
            val done = i <= route.progress*points.lastIndex
            line(a,b,done)
            val dx = b.position.x-a.position.x
            val dz = b.position.z-a.position.z
            val length = kotlin.math.hypot(dx,dz)
            if (length < .001) {
                if (i%6==phase && b.y!=a.y) for(sign in -1..1 step 2) line(b,a.shifted(.04*sign,0.0))
                continue
            }
            for (sign in -1..1 step 2) {
                val x = sign*.14*dz/length
                val z = -sign*.14*dx/length
                line(a.copy(y=floor).shifted(x,z),b.copy(y=floor).shifted(x,z),done)
                if (i%6 == phase) {
                    line(b.copy(y=floor),a.copy(y=floor).shifted(x*.55,z*.55))
                    line(b,a.shifted(x*.4,z*.4))
                }
            }
        }
        if (route.pacerFraction!=null || !end.inFront(vp)) return
        val center = end.point()
        line(center.copy(y=floor),center)
        val aim = end.forward(.45*kotlin.math.cos(end.pitch)).copy(y=end.y+.45*kotlin.math.sin(end.pitch)).point()
        line(center,aim)
        val rx=.18*kotlin.math.cos(end.yaw)
        val rz=.18*kotlin.math.sin(end.yaw)
        for(sign in -1..1 step 2) {
            val edge=aim.shifted(rx*sign,rz*sign)
            line(edge.copy(y=edge.y-.13f),edge.copy(y=edge.y+.13f))
            val row=aim.copy(y=aim.y+.13f*sign)
            line(row.shifted(-rx,-rz),row.shifted(rx,rz))
            line(center,row.shifted(rx,rz))
            line(center,row.shifted(-rx,-rz))
        }
        val x = .10*kotlin.math.cos(end.yaw)
        val z = .10*kotlin.math.sin(end.yaw)
        val left = center.shifted(-x,-z)
        val right = center.shifted(x,z)
        for (side in listOf(left,right)) {
            line(side.copy(y=side.y-.17f),side.copy(y=side.y+.17f))
            line(side,aim)
        }
        for (h in listOf(center.y-.17f,center.y+.17f)) line(left.copy(y=h),right.copy(y=h))
    }

    private var cachedTunnelPath:List<GuidePose> = emptyList()
    private var cachedTunnelRadius=0.0
    private var cachedRings:List<TunnelRing> = emptyList()
    private fun drawTunnel(route: Route) {
        if(cachedTunnelPath!=route.opticalPath || kotlin.math.abs(cachedTunnelRadius-route.corridorRadius)>.025) {
            cachedTunnelPath=route.opticalPath
            cachedTunnelRadius=route.corridorRadius
            cachedRings=movementTunnel(route.opticalPath,route.corridorRadius)
        }
        val rings = cachedRings
        for ((index, ring) in rings.withIndex()) {
            val done = ring.fraction <= route.progress
            for (n in ring.points.indices) {
                val next = (n+1) % ring.points.size
                line(ring.points[n].floorPoint(),ring.points[next].floorPoint(),done)
                if (index == 0) continue
                val prior = rings[index-1]
                if (n % 2 == 0) {
                    line(prior.points[n].floorPoint(),ring.points[n].floorPoint(),done)
                    quad(FloorQuad(prior.points[n].floorPoint(),prior.points[next].floorPoint(),
                        ring.points[n].floorPoint(),ring.points[next].floorPoint()),0,
                        1f,.82f,.53f,if(done) .035f else .08f)
                }
            }
        }
    }

    private fun vertex(point: FloorPoint, u: Float, v: Float) {
        vertices.put(point.position.x.toFloat()).put(point.y).put(point.position.z.toFloat()).put(u).put(v)
    }

    private fun quad(q: FloorQuad, kind: Int, r: Float, g: Float, b: Float, alpha: Float) {
        vertices.clear()
        vertex(q.a0, -1f, -1f)
        vertex(q.b0, 1f, -1f)
        vertex(q.a1, -1f, 1f)
        vertex(q.b1, 1f, 1f)
        vertices.position(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, vertices)
        vertices.position(3)
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 20, vertices)
        glUniform4f(tint, r, g, b, alpha)
        glUniform1i(style, kind)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }
}
