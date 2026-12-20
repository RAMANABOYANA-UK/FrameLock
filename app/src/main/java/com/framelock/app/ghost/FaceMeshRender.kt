package com.framelock.app.ghost

import kotlin.math.*

internal data class MeshPoint(val x:Float,val y:Float,val z:Float)
internal data class FaceTriangle(val a:Int,val b:Int,val c:Int) {
    val indices get()=listOf(a,b,c)
}
internal data class FaceMesh(val vertices:List<MeshPoint>,val triangles:List<FaceTriangle>) {
    val boundary:Set<Int> by lazy {
        val edges=mutableMapOf<Pair<Int,Int>,Int>()
        for(t in triangles) for((a,b) in listOf(t.a to t.b,t.b to t.c,t.c to t.a)) {
            val edge=minOf(a,b) to maxOf(a,b)
            edges[edge]=(edges[edge] ?: 0)+1
        }
        edges.filterValues { it==1 }.keys.flatMap { listOf(it.first,it.second) }.toSet()
    }
}

/** Only positions and one-based vertex indices are used; OBJ texture coordinates are ignored. */
internal fun parseFaceMesh(text:String):FaceMesh {
    val vertices=mutableListOf<MeshPoint>()
    val triangles=mutableListOf<FaceTriangle>()
    text.lineSequence().forEach { line ->
        val fields=line.trim().split(Regex("\\s+"))
        when(fields.firstOrNull()) {
            "v" -> if(vertices.size<468) {
                require(fields.size>=4)
                val (x,y,z)=fields.drop(1).take(3).map(String::toFloat)
                require(listOf(x,y,z).all(Float::isFinite))
                vertices.add(MeshPoint(x,y,z))
            }
            "f" -> {
                require(fields.size==4)
                val (a,b,c)=fields.drop(1).map { it.substringBefore('/').toInt()-1 }
                require(listOf(a,b,c).all { it in 0 until 468 })
                triangles.add(FaceTriangle(a,b,c))
            }
        }
    }
    require(vertices.size==468 && triangles.isNotEmpty())
    return FaceMesh(vertices,triangles)
}

/** Column-vector Ry * Rx * Rz, with +yaw turning the nose toward screen right. */
internal fun rotateFace(p:MeshPoint,pose:HeadPose):MeshPoint {
    fun rad(deg:Float)=(deg*PI/180).toFloat()
    val y=rad(pose.yaw); val x=rad(pose.pitch); val z=rad(pose.roll)
    val rzX=cos(z)*p.x-sin(z)*p.y
    val rzY=sin(z)*p.x+cos(z)*p.y
    val rxY=cos(x)*rzY-sin(x)*p.z
    val rxZ=sin(x)*rzY+cos(x)*p.z
    return MeshPoint(cos(y)*rzX+sin(y)*rxZ,rxY,-sin(y)*rzX+cos(y)*rxZ)
}

internal fun frontFacing(a:MeshPoint,b:MeshPoint,c:MeshPoint):Boolean =
    (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)>0f

internal data class MeshProjection(val points:List<GhostPoint>,val triangles:List<FaceTriangle>)

internal fun projectFace(mesh:FaceMesh,pose:HeadPose,center:GhostPoint,height:Float,mirrored:Boolean=false,
                         capturePose:HeadPose?=null):MeshProjection {
    val v=mesh.vertices
    val mid=MeshPoint((v.minOf{it.x}+v.maxOf{it.x})/2,(v.minOf{it.y}+v.maxOf{it.y})/2,(v.minOf{it.z}+v.maxOf{it.z})/2)
    val scale=height/(v.maxOf{it.y}-v.minOf{it.y})
    val rotation=if(mirrored) pose.copy(yaw=-pose.yaw,roll=-pose.roll) else pose
    val rotated=v.map { rotateFace(MeshPoint(it.x-mid.x,it.y-mid.y,it.z-mid.z),rotation) }
    val captured=capturePose?.let { cp -> v.map { rotateFace(it,cp) } }
    fun visible(t:FaceTriangle,p:List<MeshPoint>)=frontFacing(p[t.a],p[t.b],p[t.c])
    val triangles=mesh.triangles.filter { visible(it,rotated) && (captured==null || visible(it,captured)) }
        .sortedBy { (rotated[it.a].z+rotated[it.b].z+rotated[it.c].z)/3 }
    return MeshProjection(rotated.map { GhostPoint(center.x+scale*it.x*(if(mirrored) -1 else 1),center.y-scale*it.y) },triangles)
}

internal const val MESH_GATE_DEG=38f
/** The last three degrees taper to zero; the entry transition lasts 150 ms. */
internal fun meshOpacity(delta:Float,elapsedMs:Long):Float =
    if(!delta.isFinite() || delta<0 || delta>=MESH_GATE_DEG) 0f else
        ((MESH_GATE_DEG-delta)/3f).coerceIn(0f,1f)*(elapsedMs/150f).coerceIn(0f,1f)

/** A secondary texture must also be within the gate. Keep the nearest capture as the head outline. */
internal fun meshChoice(yaws:List<Float>,target:Float):ViewChoice? {
    val choice=chooseViews(yaws,target) ?: return null
    if(choice.deltaDeg>=MESH_GATE_DEG) return null
    val second=choice.secondary ?: return choice
    val effectiveYaw=yaws[second]*(if(choice.secondaryMirrored) -1 else 1)
    return if(abs(effectiveYaw-target)>=MESH_GATE_DEG)
        choice.copy(secondary=null,weight=1f,secondaryMirrored=false) else choice
}