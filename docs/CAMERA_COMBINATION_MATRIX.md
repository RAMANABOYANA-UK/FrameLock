# Camera combination matrix

## CameraX capture

The following are requests. A streaming preview confirms binding only. No physical comparison is recorded. Use the same subject, light, distance and framing in FrameLock and the stock app for each trial.

|Step and files|Implementation and phone check|
|---|---|
|1 · libs.versions.toml, app/build.gradle.kts|CameraX 1.5.3 supports the existing build tools. Launch on Android 8 and 15 and grant permission.|
|2 · XPhoto.kt|Standard requests JPEG 100, supported processing modes and Ultra HDR. Compare printed detail, shadow noise and highlight clipping. Check dimensions in Review with Max resolution off and on where available.|
|3 · XExtensions.kt|Enhanced uses supported Auto, HDR or Night. Hold still in dim light. Compare motion blur. Switch to Standard for guides.|
|4 · XVideo.kt|Choose advertised quality and optionally HLG or 60 fps. Walk the same path twice. Check playback, audio, stabilization and actual cadence. HDR needs a compatible player.|
|5 · XZoom.kt|Try pinch, available zoom presets, focus taps and exposure changes on a high contrast scene. Confirm controls lock during recording.|
|6 · Camera2AnalysisSource.kt|Standard samples the latest YUV frame. Check face guide alignment and exposure advice as lighting changes.|
|7 · OriginalCamera.kt, AndroidManifest.xml|Return a full photo and project video from the system handler. Cancel once and check that Gallery gains no extra take. Handler output can differ from launching the OEM app directly.|
|8–9 · XEngine.kt, CaptureActivity.kt|PreviewView fits the image. Check resize, permission denial, interruptions, low space and thermal fallback. Verify the visible tier and inspect diagnostics.|
|10 · CameraXPolicyTest.kt, CameraXSmokeTest.kt|Run policy tests and check streaming on the target device. Repeat on each lens.|

## Earlier Camera2 implementation

The following limits describe the retained legacy engine. CameraX negotiates its own streams.

Candidate policy, no physically verified rows. Record one row per device, OS, camera ID and stream set. Unknown means no evidence for the combination. Advertised means individual metadata only. Mark configured only after repeating requests succeed. Mark physically verified only after playback or photo inspection, cadence, interruption and temperature checks. Unsupported below refers to the app path and does not identify an OEM limitation.

|Profile and status|Camera and simultaneous outputs|Resolution and rate|Range, encoder, extension|Tracking, analysis and stabilization|
|---|---|---|---|---|
|A Standard Photo · advertised inputs, combination unknown|Selected Camera2 ID, texture + JPEG|Preview ≤1080p, JPEG ≤12.6 MP or smallest available, automatic rate|Default SDR, JPEG, no extension|No AR, optional ≤640×480 YUV, automatic|
|B Standard Video · advertised inputs, combination unknown|Same ID, texture + recorder|Up to 1920×1080 at ≤30 fps, supported profile or filtered AVC candidate|Default SDR, AVC and optional AAC, no extension|No AR, optional YUV, video stabilization only if offered and requested|
|C Spatial Rehearsal · device dependent, unknown|ARCore selected ID, GPU texture and ARCore CPU stream|Read current AR camera config|Default, no encoder or extension|Tracking required for precision, optional depth and face analysis, AR managed|
|D Spatial Recording · unknown, disabled|Same AR ID, all required AR surfaces plus recorder|Probe 1280×720 at 30 only if advertised|SDR AVC silent first, no extension|Shared Camera required, no optional analysis, depth or stabilization|
|E Computational Photo · unsupported in this path|Per-ID RAW + preview or separate extension session|Query size and duration per mode|RAW or Night, HDR or Bokeh individually|No AR, disable YUV and extra controls until tested|
|F High Performance · unsupported in this path|Per-ID preview and compatible encoder surface|4K, 60 and >60 fps individually outside policy|HEVC and HDR profiles unvalidated|No AR or YUV, stabilization unknown|

CameraPlan checks recorder size, minimum duration, AE ranges and AVC capabilities. Prefer exact fixed AE then the lowest containing upper bound. Missing metadata cannot confirm cadence. Retain camera-specific profiles when AE metadata is absent. Intelligence selects lens, focus, exposure bias and preferred rate by creative profile. White balance stays automatic. No automatic physical lens switch during recording or inferred subject speed. CaptureEngine retries without optional analysis, controls or audio and tries subsequent formats within its budget. Preview alone does not confirm recording. Check diagnostics for selected ID, preview, output, requested AE, YUV, reported controls and sampled cadence. Inspect saved file separately.

Per-run log: device / OS / ID / profile / streams / resolution / requested and observed fps / dynamic range / codec / extension / AR / YUV / stabilization / audio / rejected combinations / playback / status. All hardware results pending.
