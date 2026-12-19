# Camera compatibility and performance measurement

## Phase 6.1 prototype evidence

On the Pixel 8 Android 17/API 37 emulator, Camera2 ID 10 configured 1280 × 960 video at a requested 30 fps with optional analysis. Preview callback cadence was approximately 22–25 fps and one recording interval measured 15 fps. Example preview startup was 373 ms and mode confirmation took 101–160 ms. Managed heap samples were approximately 7–12 MB and thermal status was 0. The recording trials produced 1.987 s and 7.55 s clips. No physical phone Camera2 diagnostics are available for this revision, so actual supported resolutions, frame durations, AE ranges, sustained thermals and whether a phone required audio or analysis fallback are pending.

Debug ArCapabilities supplies the diagnostic dialog. Release suppresses that dialog. Both variants use the shared ArSession runtime depth capability check, session configuration and camera fallback paths. The release build has minification disabled in the current Gradle configuration.

## Phase 1 support envelope

| Capability | Requirement | Behavior when unavailable |
| --- | --- | --- |
| Clean capture | Android 8.0 or later, camera permission, rear Camera2 device and preview output | Permission retry or error with a return path. Review is available without an active camera. |
| Photo | Advertised JPEG size and working preview plus still stream | Prefer the largest size up to 12.6 MP. Use **Lower size** when offered. |
| Video | Numeric rear camera ID, compatible H.264 CamcorderProfile, matching recorder output size and two working surfaces | Prefer 1080p at a target of 30 fps. Offer lower advertised profiles up to 30 fps. No invented formats. Unsupported video leaves photo mode available. |
| Sound | Working microphone and explicit audio permission | Silent by default. Denial keeps video silent. For an audio initialization error, retry with the mic off. |
| AR guide | Compatible ARCore hardware, Google Play Services for AR, camera permission and usable tracking | Clean capture remains independent. Debug CSV walks can exercise the rules without AR. |
| Gyro, depth and light | Device sensors and valid frame evidence | Missing gyro gives unverified shake. Missing depth uses pose distance. Invalid lighting estimates do not trigger a warning. |
| MediaPipe | Compatible local Face Landmarker task file and video | Optional benchmark only. A failed GPU delegate retries on CPU and labels the fallback. |

The prototype is portrait-only. Verify orientation on the actual sensor. The app uses the first rear Camera2 ID and makes no promises about focal length, stabilization, auxiliary lenses, simultaneous AR and capture, or sustained frame rate. An advertised stream does not guarantee that the combination will start. A 32 MiB storage reserve plus five seconds of estimated audio and video space is required to start a recording. File size limits and interruption handling cannot protect against abrupt power loss.

## Performance protocol

Use the same phone, camera, ambient temperature, screen brightness, battery state and scene for repeated trials. Report app revision, OS, device, AR service version, resolution, audio setting, warm-up, duration and sample count. Run a cold start and at least three warm trials for guide and capture separately. Mark unavailable fields as unmeasured.

| Metric | Collect and interpret |
| --- | --- |
| Startup | Trace launch to the first displayed camera buffer using Android Studio System Trace. Activity start time alone does not measure camera readiness. |
| Preview throughput | In guide mode compute the change in `arFrames` over the elapsed interval from debug logs. This counts callbacks, which can include repeated camera images. Use a SurfaceFlinger trace for actual presentation cadence. |
| Recording cadence | Inspect a local test clip's video presentation timestamps on-device with MediaExtractor. Divide intervals by the first-to-last timestamp span. Report median and p95 intervals and gaps over 1.5× the requested interval. Gaps are not definitive encoder drop counts. |
| Visual inference | Use the local eyeline benchmark. Keep CPU and GPU results separate, including fallback status and the number of samples. |
| Memory and CPU | Sample `adb shell dumpsys meminfo com.framelock.app` and `adb shell dumpsys cpuinfo` at a fixed interval. Compare idle preview, recording and review. Sampling can miss peaks. |
| Thermal and energy | Record `adb shell dumpsys thermalservice` and `adb shell dumpsys battery` before, during and after a sustained run. Use unplugged, matched conditions for energy comparisons. Do not infer power from a short battery percentage change. |
| Camera release | Check `adb shell dumpsys media.camera` in guide, capture, review and background. Repeat rapid transitions and check for busy errors, stale callbacks and camera ownership after teardown. |

There are no device performance claims from Phase 1. No automatic thermal policy or live visual inference is active. A future analysis scheduler should bound work to one job, discard stale frames, reduce inference under elevated heat and suspend optional analysis under severe heat. Never reduce capture reliability to maintain an analysis rate.
