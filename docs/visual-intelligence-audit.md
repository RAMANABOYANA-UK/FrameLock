> Historical reference from 85443b0. Feature descriptions and counts below apply to that revision. See [current verification](phone-validation.md).

# Phase 3 audit and P3.1 camera analysis pipeline

## Audit of the current app

| Area | Present behavior | Limits and evidence |
| --- | --- | --- |
| AR guide | ARCore owns the GL camera preview; frame callbacks update anchors, camera pose, depth and live continuity. | ARCore session creation was unavailable on the emulator used for Phase 1. Real tracking, cadence and pose drift remain unverified on a phone. |
| Clean camera | A separate Camera2 `CaptureActivity` captures JPEG or MediaRecorder video to app-private storage. `CaptureQueue` serializes camera handoff; capture pauses AR. | Emulator capture and playback are documented. Concurrent stream support, camera handoff timing, sustained FPS and physical-device recording remain unverified. |
| Frame Memory | Local image and JSON metadata; manual subject region; spatial pose error and deterministic grayscale feature matching. Recreate runs on a bounded worker and has a thermal pause. | The spatial comparison is same-session only. There is no visual relocalization, automatic subject detection, identity recognition or semantic subject alignment. |
| Continuity | Pure Kotlin action-line, angle, distance, path, shake and take-review rules; shot library has 71 entries with LIVE/guide/reference distinctions. | Rules mostly use phone pose and gyro. Camera pixels do not yet feed shot-aware composition checks. |
| MediaPipe | Optional Face Landmarker benchmark over a locally selected recorded video, with CPU/GPU timing and fallback. | No bundled model and no live face pipeline. The benchmark is not real-time subject tracking. |
| Thermal and scheduling | Recreate throttles its feature work and the benchmark samples memory. | There is no app-wide thermal-aware model scheduler or measured analysis performance target. |
| CI and tests | JVM core and app unit-test tasks run in CI. | CI does not assemble the APK or exercise a physical camera. No physical-device validation results are available. |

The main resource boundary is intentional: ARCore and Camera2 are not opened at the same time. Clean capture does not inherit AR poses or take scores. Frame Memory and the recorded-video benchmark have their own explicitly scoped image paths; they are not live camera analyzers.

## P3.1 implementation

`CameraAnalysisFrame` carries camera sensor timestamp, image dimensions, rotation, camera configuration, optional intrinsics, optional pose and tracking state, an owned grayscale image, and optional Camera2 exposure/focus metadata. Unavailable values are null. ARCore uses its frame timestamp and pose. Camera2 uses the image sensor timestamp and only attaches a capture result with that exact timestamp; unmatched values remain unavailable.

`LatestFrameAnalysisPipeline` is shared by the AR and Camera2 adapters. It has one worker and one waiting slot. New work replaces stale queued work. A stop invalidates queued work and prevents stale results from being delivered. Deferred ARCore images are downsampled and closed on the worker; replaced, stopped and completed jobs release their image lease. Camera2 image copying runs on a dedicated image callback thread, with `acquireLatestImage()` and a two-image reader bound.

ARCore and Camera2 analysis input is sampled no faster than 5 Hz. ARCore input is skipped during Replay and Recreate. Recreate keeps its existing capture and alignment path so that the two consumers do not acquire the same live frame. Camera2 requests a supported YUV analysis output up to 640×480. If the device rejects the added stream combination, the session is retried without analysis so ordinary preview/capture can continue. Recreate drains but does not forward those analysis images.

The pipeline currently forwards the frame snapshot through a no-op processor. It does not yet detect faces, estimate pose, evaluate composition, or change guidance. Those belong to later milestones. The Camera2 analysis output can still compete for hardware bandwidth on devices that accept the stream; configuration fallback does not establish acceptable performance.

## Still unverified

- Camera2 YUV stream support together with the app's photo and video surface combinations on physical devices.
- Capture cadence and encoder impact while the extra YUV stream is active.
- ARCore camera-image acquisition cadence, GPU/CPU contention, and GL frame impact on a phone.
- Exposure/focus timestamp coverage across camera vendors.
- Thermal behavior, memory peaks, and target inference rates. No inference is active in P3.1.
- Correct preview rotation/cropping against live physical-camera frames.

## P3.1 verification

- **JVM** — 102 `:core-continuity:test` tests and 65 `:app:testDebugUnitTest` tests passed. New tests use synthetic byte planes, timestamps, and worker latches; they verify bounded latest-frame behavior, lifecycle invalidation, lease cleanup, stride sampling, exact timestamp lookup, and rotation arithmetic.
- **Build** — `:app:assembleDebug` succeeded. The APK is `app/build/outputs/apk/debug/app-debug.apk`.
- **Hardware** — No camera stream or AR frame path was exercised on a phone. The local ADB server failed to start during the device check, so hardware availability could not be established. Physical stream-combination fallback, rotation, tracking impact and sustained throughput remain unverified.
- **Scope** — No Gradle files, library versions, core modules, network behavior or API keys were changed. P3.1 has no visual model and does not yet meet Phase 3's real-time detection acceptance criterion.
