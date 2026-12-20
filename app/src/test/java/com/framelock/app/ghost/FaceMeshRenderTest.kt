package com.framelock.app.ghost

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FaceMeshRenderTest {
    @Test fun canonicalModelHasExpectedTopology() {
        val file=listOf(File("src/main/assets/canonical_face_model.obj"),File("app/src/main/assets/canonical_face_model.obj")).first { it.isFile }
        val mesh=parseFaceMesh(file.readText())
        assertEquals(468,mesh.vertices.size)
        assertEquals(898,mesh.triangles.size)
        assertTrue(mesh.triangles.flatMap { it.indices }.all { it in 0 until 468 })
        assertTrue(mesh.boundary.isNotEmpty())
        val projected=projectFace(mesh,HeadPose(0f,0f,0f),GhostPoint(0f,0f),100f)
        assertTrue(projected.triangles.size>400)
    }

    @Test fun yawPitchAndRollUseColumnVectorConvention() {
        val forward=MeshPoint(0f,0f,1f)
        assertEquals(1f,rotateFace(forward,HeadPose(90f,0f,0f)).x,.0001f)
        assertEquals(-1f,rotateFace(forward,HeadPose(0f,90f,0f)).y,.0001f)
        assertEquals(1f,rotateFace(MeshPoint(1f,0f,0f),HeadPose(0f,0f,90f)).y,.0001f)
    }

    @Test fun weakPerspectiveAndBackFaceCulling() {
        val mesh=FaceMesh(listOf(MeshPoint(-1f,-1f,0f),MeshPoint(1f,-1f,0f),MeshPoint(1f,1f,0f),MeshPoint(-1f,1f,0f)),
            listOf(FaceTriangle(0,1,2),FaceTriangle(0,2,3),FaceTriangle(2,1,0)))
        val p=projectFace(mesh,HeadPose(0f,0f,0f),GhostPoint(100f,200f),80f)
        assertEquals(GhostPoint(60f,240f),p.points[0])
        assertEquals(GhostPoint(140f,160f),p.points[2])
        assertEquals(2,p.triangles.size)
        val turned=projectFace(mesh,HeadPose(60f,0f,0f),GhostPoint(100f,200f),80f)
        assertEquals(40f,turned.points[1].x-turned.points[0].x,.001f)
        val mirror=projectFace(mesh,HeadPose(60f,0f,0f),GhostPoint(100f,200f),80f,true)
        assertEquals(200f-turned.points[0].x,mirror.points[0].x,.001f)
    }

    @Test fun textureSelectionRejectsDistantSources() {
        val choice=meshChoice(listOf(-10f,60f),15f)!!
        assertEquals(0,choice.primary)
        assertNull(choice.secondary)
        assertEquals(1f,choice.weight)
        assertNull(meshChoice(listOf(0f),60f))
        assertNotNull(meshChoice(listOf(0f,30f),20f)?.secondary)
    }

    @Test fun gateAndFadeNeverClaimUnsupportedAngles() {
        assertEquals(0f,meshOpacity(38f,1000))
        assertEquals(0f,meshOpacity(39f,1000))
        assertEquals(0f,meshOpacity(10f,0))
        assertEquals(.5f,meshOpacity(10f,75))
        assertEquals(1f,meshOpacity(10f,150))
        assertEquals(.5f,meshOpacity(36.5f,150))
        assertEquals(0f,meshOpacity(Float.NaN,150))
    }
}
