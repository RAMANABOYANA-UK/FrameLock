package com.framelock.app.capture

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClipRecordTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun corruptOrMissingMetadataDoesNotHideOrAlterOriginal() {
        val file = File(temp.newFolder("captures"), "123-demo.jpg").apply { writeText("original") }
        val initial = ClipRecords.read(file)
        assertEquals(123L,initial.capturedMs)
        assertNull(initial.sceneId)
        ClipRecords.sidecar(file).writeText("{")
        File(file.parentFile,file.name+".scene.json").writeText("{")
        assertEquals(initial,ClipRecords.read(file))
        ClipRecords.update(file) { it.copy(decision=Decision.REJECT) }
        ClipRecords.update(file) { it.copy(gallery="content://example/1") }
        val current=ClipRecords.read(file)
        assertEquals(Decision.REJECT,current.decision)
        assertEquals(initial.id,current.id)
        assertEquals("content://example/1",current.gallery)
        assertEquals("original",file.readText())
    }

    @Test fun interruptedWriteKeepsLastGoodRecordAndProjectProtectsOriginal() {
        val file=File(temp.newFolder("captures"),"clip.mp4").apply { writeText("video") }
        val kept=ClipRecords.update(file) { it.copy(decision=Decision.KEEP) }
        File(ClipRecords.sidecar(file).path+".tmp").writeText("partial")
        assertEquals(kept,ClipRecords.read(file))
        ProjectStore(File(temp.root,"film-project.json")).save(
            FilmProject("test",listOf(ProjectShot("1","wide",listOf(file.name)))))
        assertTrue(runCatching { ClipRecords.removeLocal(temp.root,file) }.isFailure)
        assertEquals("video",file.readText())
    }
}
