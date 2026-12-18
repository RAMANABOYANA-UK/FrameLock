package com.framelock.app.memory

import com.framelock.core.model.FrameMemory
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class FrameStoreTest {
    @get:Rule val temporary=TemporaryFolder()
    @Test fun persistenceRenameDeleteAndCorruption() {
        val folder=temporary.newFolder()
        val store=FrameStore(folder)
        val reference=FrameMemory(UUID.randomUUID().toString(),"First",123,320,240)
        store.save(reference,byteArrayOf(1,2,3))
        assertEquals(reference,FrameStore(folder).list().single())
        val renamed=store.rename(reference,"Next")
        assertEquals(renamed,FrameStore(folder).list().single())
        val metadata=java.io.File(folder,"${reference.id}/metadata.json")
        val original=metadata.readText()
        metadata.writeText(original.dropLast(1)+",\"futureField\":true}")
        assertEquals(renamed,FrameStore(folder).list().single())
        metadata.writeText(original.dropLast(1)+",\"version\":2}")
        assertTrue(store.list().isEmpty())
        metadata.writeText("invalid")
        assertTrue(store.list().isEmpty())
        store.delete(reference.id)
        assertTrue(store.list().isEmpty())
    }
}
