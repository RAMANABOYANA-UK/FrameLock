package com.framelock.app

import com.framelock.core.model.ShotLibrary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class AssetShotLibraryTest {
    @Test fun assetMatchesJvmLibraryAndSupportsLookup() {
        val jvm = ShotLibrary.load()
        val entries = ShotLibrary.fromJson(File("src/main/assets/shot_library.json").readText())
        assertEquals(71, entries.size)
        assertEquals(jvm, entries)
        for (entry in entries) assertEquals(entry, ShotLibrary[entry.id])
    }
}
