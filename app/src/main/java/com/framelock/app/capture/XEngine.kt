package com.framelock.app.capture

import android.hardware.camera2.*
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.camera.camera2.interop.*
import androidx.camera.core.*
import androidx.camera.core.Camera
import androidx.camera.core.resolutionselector.*
import androidx.camera.extensions.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.framelock.app.vision.VisualAnalysisRuntime
import java.io.File
import java.util.concurrent.Executor

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class,ExperimentalGetImage::class)
internal class XEngine(val host: ComponentActivity,val view: PreviewView,val mode: Mode,
    val id: String?,val settings: QualitySettings,
    val originalAvailable: Boolean,
    val onDetails: (CaptureDetails) -> Unit,
    val update:(Stage,CameraPlan?,String?,File?)->Unit) {
    private val main=ContextCompat.getMainExecutor(host)
    private val worker=Executor { CaptureQueue.worker.post(it) }
    private var provider: ProcessCameraProvider?=null
    private var manager: ExtensionsManager?=null
    private var image: ImageCapture?=null
    private var video: VideoCapture<Recorder>?=null
    private var recording: Recording?=null
    @Volatile private var plan: CameraPlan?=null
    @Volatile private var generation=0
    private var closed=false
    private var busy=false
    private var level=0
    var camera: Camera?=null
    var analysisAvailable=false
    var feedback="Opening"
    private val requested = CaptureRequested(
        camera = id,
        tier = if (mode == Mode.PHOTO && settings.enhanced) Tier.Enhanced else Tier.Standard,
        extension = settings.extension?.let(::extensionName).takeIf { mode == Mode.PHOTO && settings.enhanced },
        jpegQuality = 100.takeIf { mode == Mode.PHOTO },
        videoQuality = settings.choice?.let(::requestedVideoQuality).takeIf { mode == Mode.VIDEO },
        fps = 60.takeIf { mode == Mode.VIDEO && settings.fast },
        hdr = settings.hdr.takeIf { mode == Mode.VIDEO },
        stabilization = true.takeIf { mode == Mode.VIDEO }
    )
    private var requestedPhotoSize: CaptureSize? = null
    @Volatile private var actual = CaptureActual()
    private var requestedAudio: Boolean? = null
    @Volatile private var recordingStarted = false
    private var lastDetails: CaptureDetails? = null
    private var lastNotices = emptyList<CaptureNotice>()

    private fun details() = CaptureDetails(
        requested.copy(photoSize = requestedPhotoSize, audio = requestedAudio), actual
    )

    private fun publishDetails() {
        val details = details()
        if (details == lastDetails) return
        val notices = buildCaptureNotices(details.requested, details.actual)
        (notices - lastNotices.toSet()).forEach {
            CameraDiagnostics.record("${it.severity} ${it.kind} ${it.message}")
        }
        CameraDiagnostics.record("Capture requested=${details.requested} actual=${details.actual}")
        lastNotices = notices
        lastDetails = details
        onDetails(details)
    }
    private val source=Camera2AnalysisSource(VisualAnalysisRuntime.pipeline)

    fun alternateCameraId(): String? {
        val active = camera?.cameraInfo ?: return null
        val selector = if (active.lensFacing == CameraSelector.LENS_FACING_FRONT)
            CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        return runCatching {
            provider?.availableCameraInfos?.let(selector::filter)?.firstOrNull()
                ?.let { Camera2CameraInfo.from(it).cameraId }
        }.getOrNull()
    }

    fun open() {
        view.postDelayed({ if(!closed && generation==0) unavailable() },12000)
        val future=ProcessCameraProvider.getInstance(host)
        future.addListener({
            if(!closed) runCatching {
                val service=future.get()
                provider=service
                val extensions=ExtensionsManager.getInstanceAsync(host,service)
                extensions.addListener({
                    manager=runCatching { extensions.get() }.getOrNull()
                    bind()
                },main)
            }.onFailure { unavailable() }
        },main)
    }

    private fun unavailable() {
        close()
        actual = CaptureActual(unavailable = true, originalOffered = originalAvailable)
        publishDetails()
        update(Stage.CLOSED,null,"Camera unavailable",null)
    }

    private fun retry(error:String) {
        if(closed || busy) return
        CameraDiagnostics.record("CameraX fallback $level $error")
        if(level++>=3) return unavailable()
        bind()
    }

    private fun bind() {
        if(closed) return
        val service=provider ?: return
        val token=++generation
        cleanup()
        service.unbindAll()
        runCatching {
            val base=if(id==null || level>=3) CameraSelector.DEFAULT_BACK_CAMERA else
                CameraSelector.Builder().addCameraFilter { cameras ->
                    cameras.filter { Camera2CameraInfo.from(it).cameraId==id }
                }.build()
            val info=base.filter(service.availableCameraInfos).first()
            val interop=Camera2CameraInfo.from(info)
            val hot=DeviceCapabilityEngine.thermal(host)>=3
            val safe=level>=2 || hot
            settings.extensions=if(mode==Mode.PHOTO && !hot) manager?.modesFor(base).orEmpty() else emptyList()
            val ext=settings.extension?.takeIf { it in settings.extensions } ?: settings.extensions.firstOrNull()
            val tier=tier(settings.enhanced && level==0,ext!=null,false)
            val enhanced=tier==Tier.Enhanced
            val selector=if(enhanced) checkNotNull(manager).getExtensionEnabledCameraSelector(base,checkNotNull(ext)) else base
            val map=interop.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val jpegSizes = (map?.getOutputSizes(android.graphics.ImageFormat.JPEG).orEmpty().toList() +
                runCatching { map?.getHighResolutionOutputSizes(android.graphics.ImageFormat.JPEG).orEmpty() }.getOrDefault(emptyArray()))
                .map { CaptureSize(it.width,it.height) }
            settings.maxAvailable = jpegSizes.any { it.pixels > 50_000_000 }
            if (mode == Mode.PHOTO && requestedPhotoSize == null) {
                requestedPhotoSize = if (settings.maximum) jpegSizes.maxByOrNull { it.pixels }
                else jpegSizes.filter { it.pixels <= 50_000_000 }.maxByOrNull { it.pixels }
            }
            val builder=Preview.Builder()
            if(!safe) builder.setResolutionSelector(ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY).build())
            var logged=false
            val callback=object:CameraCaptureSession.CaptureCallback(){
                override fun onCaptureCompleted(s:CameraCaptureSession,r:CaptureRequest,result:TotalCaptureResult){
                    if(token!=generation) return
                    source.onCaptureResult(result,plan)
                    val still = r[CaptureRequest.CONTROL_CAPTURE_INTENT] == CaptureRequest.CONTROL_CAPTURE_INTENT_STILL_CAPTURE
                    val jpegQuality = if (still) result[CaptureResult.JPEG_QUALITY]?.toInt() else null
                    val stabilization = if (mode == Mode.VIDEO && recordingStarted)
                        result[CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE]
                            ?.let { it != CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE_OFF }
                    else null
                    val evidence = actual
                    if (jpegQuality != null && jpegQuality != evidence.jpegQuality ||
                        stabilization != null && stabilization != evidence.stabilization) {
                        main.execute {
                            if (token == generation && (jpegQuality != null || recordingStarted)) {
                                actual = actual.copy(jpegQuality = jpegQuality ?: actual.jpegQuality,
                                    stabilization = stabilization ?: actual.stabilization)
                                publishDetails()
                            }
                        }
                    }
                    if(!logged || r[CaptureRequest.CONTROL_CAPTURE_INTENT]==CaptureRequest.CONTROL_CAPTURE_INTENT_STILL_CAPTURE){
                        logged=true
                        CameraDiagnostics.record("Reported NR=${result[CaptureResult.NOISE_REDUCTION_MODE]} edge=${result[CaptureResult.EDGE_MODE]} stabilization=${result[CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE]}")
                    }
                }
            }
            if(!enhanced) Camera2Interop.Extender(builder).setSessionCaptureCallback(callback)
            val preview=builder.build()
            preview.setSurfaceProvider(view.surfaceProvider)
            image=if(mode==Mode.PHOTO) still(info,settings.maximum,safe || enhanced) else null
            video=if(mode==Mode.VIDEO) movie(info,settings,safe) else null
            val analysis=if(!enhanced && !hot && level<3) ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(Size(640,480)).build() else null
            val capture:UseCase=image ?: checkNotNull(video)
            val bound=service.bindToLifecycle(host,selector,*listOfNotNull(preview,capture,analysis).toTypedArray())
            camera=bound
            view.gestures(bound) { !busy && !closed }
            val size=checkNotNull(image?.resolutionInfo ?: video?.resolutionInfo).resolution
            val display=checkNotNull(preview.resolutionInfo)
            val config=CameraPlan(interop.cameraId,display.resolution,
                Format(size.width,size.height,if(video==null) 0 else if(settings.fast && settings.fastAvailable && !safe) 60 else 30,0),
                display.rotationDegrees,null,false,analysis?.resolutionInfo?.resolution,
                mirrored=info.lensFacing==CameraSelector.LENS_FACING_FRONT)
            plan=config
            analysisAvailable=analysis!=null
            val selectedSize = CaptureSize(size.width,size.height)
            actual = CaptureActual(
                camera = interop.cameraId, tier = tier,
                extension = if (enhanced) ext?.let(::extensionName) else null,
                photoSize = selectedSize.takeIf { mode == Mode.PHOTO },
                videoSize = selectedSize.takeIf { mode == Mode.VIDEO },
                fpsTarget = 60.takeIf { video != null && !safe && settings.fast && settings.fastAvailable },
                fpsDefault = video != null && (safe || !settings.fastAvailable),
                hdr = video?.let { it.dynamicRange == DynamicRange.HLG_10_BIT },
                stabilization = video?.let { false.takeIf { safe || !Recorder.getVideoCapabilities(info).isStabilizationSupported } },
                analysis = analysisAvailable, thermal = hot, reduced = safe
            )
            analysis?.setAnalyzer(worker) { proxy ->
                try {
                    if(token==generation) proxy.image?.let { source.accept(it,config.copy(rotation=proxy.imageInfo.rotationDegrees)) }
                } finally { proxy.close() }
            }
            feedback="$tier · ${interop.cameraId} · $size · "+if(enhanced) "extension $ext · guides off" else if(image!=null) "JPEG 100" else "Recorder"
            CameraDiagnostics.record(feedback)
            cleanup={
                info.cameraState.removeObservers(host)
                view.previewStreamState.removeObservers(host)
            }
            var ready=false
            info.cameraState.observe(host) { state ->
                if(state.error!=null && token==generation) view.post { if(token==generation) retry("camera error") }
            }
            view.previewStreamState.observe(host) {
                if(!ready && token==generation && it==PreviewView.StreamState.STREAMING){
                    ready=true
                    publishDetails()
                    update(Stage.READY,config,when {
                        enhanced -> "Enhanced · guides off · hold still"
                        hot -> "Standard · cooling down, guides off"
                        level>0 -> "Standard · reduced camera settings"
                        else -> "Standard"
                    },null)
                }
            }
            view.postDelayed({ if(!ready && token==generation) retry("preview timeout") },8000)
        }.onFailure { retry(it.toString()) }
    }

    private var cleanup:()->Unit={}
    private fun complete(media:LocalMedia,ok:Boolean,storageLimited:Boolean = false) {
        worker.execute {
            val saved=if(ok) runCatching { media.finish() }.getOrNull() else null
            val evidence = saved?.let { readCaptureFile(it) }
            main.execute {
                recordingStarted = false
                actual = actual.withFileEvidence(evidence).copy(storage = storageLimited || actual.storage)
                publishDetails()
                if (saved != null) {
                    val summary = details()
                    worker.execute {
                        runCatching { ClipRecords.update(saved) { it.copy(captureDetails = summary) } }
                            .onFailure { CameraDiagnostics.record("Capture details could not be saved: ${it.javaClass.simpleName}") }
                    }
                }
                close()
                update(Stage.CLOSED,plan,"Capture failed. Try Original camera quality.",saved)
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun shutter(audio:Boolean, intendedAudio:Boolean) {
        if(closed || busy) return
        busy=true
        val media=LocalMedia(host,mode)
        requestedAudio = intendedAudio.takeIf { mode == Mode.VIDEO }
        actual = actual.copy(storage = false, audio = null)
        runCatching {
            if (media.available <= RESERVE_BYTES) {
                actual = actual.copy(storage = true)
                error("Free up storage before capturing.")
            }
            image?.let {
                it.takePicture(ImageCapture.OutputFileOptions.Builder(media.pending).build(),main,
                    object:ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output:ImageCapture.OutputFileResults)=complete(media,true)
                        override fun onError(e:ImageCaptureException)=complete(media,false)
                    })
                return
            }
            val budget=recordingBudget(media.available,40_000_000)
            if (budget <= 0) {
                actual = actual.copy(storage = true)
                error("Free up space before recording.")
            }
            val options=FileOutputOptions.Builder(media.pending).setFileSizeLimit(budget).build()
            val pending=checkNotNull(video).output.prepareRecording(host,options)
            val sound=audio && runCatching { pending.withAudioEnabled() }.isSuccess
            actual = actual.copy(audio = sound)
            publishDetails()
            recording=pending.start(main) { event ->
                when(event) {
                    is VideoRecordEvent.Start -> if(!closed) {
                        recordingStarted = true
                        update(Stage.RECORDING,plan,null,null)
                    }
                    is VideoRecordEvent.Finalize -> complete(media,!event.hasError() ||
                        event.error==VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED ||
                        event.error==VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
                        storageLimited = event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED ||
                            event.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE)
                }
            }
        }.onFailure { busy=false; publishDetails(); update(Stage.READY,plan,it.message,null) }
    }

    fun stop() { recording?.stop() }
    fun close() {
        if(closed) return
        closed=true
        generation++
        cleanup()
        recording?.close()
        provider?.unbindAll()
    }
}
