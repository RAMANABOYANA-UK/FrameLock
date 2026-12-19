package com.framelock.app.capture

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.ar.core.RecordingConfig
import com.google.ar.core.Session
import java.io.File
import java.nio.ByteBuffer

/** Keep the sensor dataset out of the media library. Export the primary camera track only. */
internal class ArClip(private val context:Context) {
    private var recording:Pair<Session,File>?=null
    fun start(session:Session?):Boolean {
        if(session==null || recording!=null) return false
        val file=runCatching { File.createTempFile("ar-camera-", ".mp4",context.cacheDir) }.getOrNull() ?: return false
        return try {
            session.startRecording(RecordingConfig(session).setMp4DatasetUri(Uri.fromFile(file)).setAutoStopOnPause(true))
            recording=session to file
            true
        } catch(e:Exception) { file.delete();false }
    }

    fun stop() {
        val (session,file)=recording ?: return
        recording=null
        val ended=runCatching { session.stopRecording() }.isSuccess
        kotlin.concurrent.thread(name="FrameLock AR export") {
            val success=try {
                check(ended)
                val output=LocalMedia(context,Mode.VIDEO)
                try {
                    extract(file,output.pending)
                    output.finish()
                } finally { output.pending.delete() }
                true
            } catch(e:Exception) { false } finally { file.delete() }
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context,if(success) "AR video saved in Gallery" else "AR video could not be saved",Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun extract(source:File,out:File) {
        val reader=MediaExtractor()
        try {
            reader.setDataSource(source.path)
            val index=(0 until reader.trackCount).first {
                reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true
            }
            reader.selectTrack(index)
            val format=reader.getTrackFormat(index)
            val writer=MediaMuxer(out.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                if(format.containsKey(MediaFormat.KEY_ROTATION)) writer.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
                val track=writer.addTrack(format)
                writer.start()
                val buffer=ByteBuffer.allocateDirect(8*1024*1024)
                val info=MediaCodec.BufferInfo()
                val start=reader.sampleTime
                while(reader.sampleTime>=0) {
                    buffer.clear()
                    val size=reader.readSampleData(buffer,0)
                    if(size<0) break
                    info.set(0,size,reader.sampleTime-start,if ((reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC)!=0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    writer.writeSampleData(track,buffer,info)
                    if(!reader.advance()) break
                }
                writer.stop()
            } finally { writer.release() }
        } finally { reader.release() }
    }
}
