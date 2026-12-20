package com.framelock.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.framelock.app.capture.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class GallerySmokeTest {
    @Test fun repeatSaveReusesPublishedImageAfterLostReceipt() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val file=File.createTempFile("gallery-test-", ".jpg",context.cacheDir)
        val bitmap=Bitmap.createBitmap(48,32,Bitmap.Config.ARGB_8888)
        val resolver=context.contentResolver
        val created=mutableSetOf<Uri>()
        try {
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)) }
            assertEquals(48,inspectCapture(file).width)
            repeat(2) {
                val record=GalleryExport.save(resolver,file,context.packageName)
                created.add(Uri.parse(checkNotNull(record.gallery)))
                ClipRecords.sidecar(file).writeText("{")
            }
            assertEquals(1,created.size)
            assertArrayEquals(file.readBytes(),resolver.openInputStream(created.single())!!.use { it.readBytes() })
        } finally {
            bitmap.recycle()
            created.forEach { resolver.delete(it,null,null) }
            ClipRecords.sidecar(file).delete()
            file.delete()
        }
    }
}
