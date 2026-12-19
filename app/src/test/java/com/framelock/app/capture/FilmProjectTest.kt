package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FilmProjectTest {
    @Test fun templatesContainActualLibraryEntries() {
        FilmTemplates.entries.keys.forEach { name ->
            val project = FilmTemplates.create(name)
            assertEquals(5, project.shots.size)
            assertTrue(project.shots.all { com.framelock.core.model.ShotLibrary[it.type] != null })
        }
    }
    @Test fun selectedTakeAndOrderSurviveReload() {
        val file = File.createTempFile("film-project", ".json")
        try {
            val initial = FilmTemplates.create("Travel cinematic")
            val updated = initial.update(initial.shots.first().id) {
                it.copy(takes = listOf("take.mp4"), selected = "take.mp4", startMs = 100, endMs = 3000)
            }.move(0, 2)
            val store = ProjectStore(file)
            store.save(updated)
            assertEquals(updated, store.load())
            assertEquals("take.mp4", store.load()!!.shots[2].selected)
            assertEquals(updated, updated.move(0, -1))
        } finally { file.delete() }
    }
}
