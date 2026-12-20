package com.framelock.app.capture

import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

internal class OriginalCamera(private val host: ComponentActivity,
    private val onLaunch: () -> Unit,
    private val onLowStorage: () -> Unit,
    private val done: (File?) -> Unit) {
    private val folder by lazy { File(host.captureFolder(),"incoming") }
    private var name: String? = null
    val waiting get() = name != null
    private val photo = host.registerForActivityResult(ActivityResultContracts.TakePicture(),::finish)
    private val video = host.registerForActivityResult(ActivityResultContracts.CaptureVideo(),::finish)

    fun save(out: Bundle) = out.putString("original",name)
    fun restore(state: Bundle?) { name=state?.getString("original") }
    fun available(mode: Mode) = Intent(if(mode==Mode.PHOTO) MediaStore.ACTION_IMAGE_CAPTURE
        else MediaStore.ACTION_VIDEO_CAPTURE).resolveActivity(host.packageManager)!=null

    fun launch(mode: Mode) {
        runCatching {
            folder.mkdirs()
            if (folder.usableSpace <= RESERVE_BYTES) {
                onLowStorage()
                error("Free up storage before capturing.")
            }
            val filename=UUID.randomUUID().toString()+if(mode==Mode.PHOTO) ".jpg" else ".mp4"
            name=filename
            val output=File(folder,filename)
            check(output.createNewFile())
            val uri=FileProvider.getUriForFile(host,host.packageName+".captures",output)
            if(mode==Mode.PHOTO) photo.launch(uri) else video.launch(uri)
            onLaunch()
        }.onFailure { finish(false) }
    }

    private fun finish(ok: Boolean) {
        val source=name?.let { File(folder,it) }
        name=null
        if(!ok || source==null) return done(null)
        CaptureQueue.worker.post {
            val saved=runCatching {
                val media=LocalMedia(host,if(source.extension=="jpg") Mode.PHOTO else Mode.VIDEO)
                check(source.renameTo(media.pending))
                media.finish()
            }.getOrNull()
            host.runOnUiThread { if(!host.isDestroyed) done(saved) }
        }
    }
}
