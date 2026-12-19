# Immersive Visual Director

## Camera audit

| Entry | Existing behavior | Phase 7.1 checkpoint |
| --- | --- | --- |
| Spatial Director (ArActivity) | ARCore anchors, 6DoF dock, fixed-speed pacer, map and optional face evidence | Adaptive optical-center tunnel, dominant-error collar, moving gate, suggested subject figures and measured face/body outlines |
| Studio live AR | Actor marks, action line and continuity rehearsal | Selected shot route and world dock from the locked starting pose, with one correction in the finder |
| Studio demo | Sample walk and still image | Existing replay workflow |
| Photo / Video (CaptureActivity) | Camera2 clean media, composition guides and capture settings | Existing separate camera pipeline; spatial tracking pauses during capture |
| Creative shot guide | Shot illustrations and capture entry | Shot-specific visual recipes, procedural 3D rehearsal for applicable shots, speed control |

The spatial camera fallback also shows the instructional rehearsal where applicable. Drag horizontally to rotate the demonstration and tap to replay. The scene is an example with invented coordinates, independent of sensor measurements.

## Geometry

The GLES floor renderer draws a sampled, eight-sided corridor at the intended optical center. Its radius widens with estimated subject distance, depth capability and reported measurement uncertainty. With unknown uncertainty, a conservative instructional allowance is used. It represents neither calibrated precision nor obstacle clearance. Rings are spaced approximately 0.18 m apart (bounded to 24 intervals); completed portions are subdued. Pan and tilt use a stationary optical center and therefore have no walking tunnel. The dock connects measured and target centers, and the screen collar chooses lateral, height, distance, yaw, pitch or roll according to the dominant correction. Confirmed lime alignment still requires the existing uncertainty-aware evaluator.

## Rehearsal and pacing

Ghost Pacer uses arc-length interpolation of sampled camera positions and quaternion interpolation of rotations. It supports constant speed (0.3 m/s for translational paths), fixed duration, smooth ease in/out, beginner mode that waits for the camera to catch up, and manually advanced 10% steps. A frame-clock gap does not advance the gate. Pro diagnostics display desired speed, observed and target progress, and cross-track error. Movement extent can be shortened to 25%, 50%, 75% or 100% of the original plan. Use a clear observed space; the plan does not certify a safe walking route.

All 71 library entries have a visual recipe based on their shot settings, subject representation, angle, movement, composition and guidance classification. Applicable shots have a procedural example with illustrated figures or a product volume. Composition and reference techniques retain specific instructional guides. The examples are not environmental reconstructions.

## Subject geometry

The existing latest-frame worker uses bundled MediaPipe Face Landmarker and the Apache-2.0 Pose Landmarker Lite model. The latter is the unmodified Google float16 version 1 model (5,777,746 bytes). Its SHA-256 and license are recorded in the included asset notices. [Model card](https://huggingface.co/litert-community/MediaPipe-PoseLandmarker-Lite).

The app displays visible face contours, eye lines, shoulders and body joints in normalized image coordinates. It suppresses ambiguous multi-person detections, stale observations and body joints with visibility or presence below 0.65. Full-body framing requires visible head, shoulders, hips, knees, ankles and feet. Missing evidence does not confirm alignment. No model-estimated body depth is projected into the AR world. Suggested standing, seated and product shapes use validated user-selected anchors and illustrative dimensions; they are independent of detected image landmarks. At elevated thermal status the worker skips landmark analysis.

## Spatial LightScout

Up to 16 comparable observations are kept in the current tracking session. The best observed view is chosen for the selected creative intention, and previously sampled positions appear in the AR preview and scene map with their measured viewing directions. The light grid shows sampled image highlights and shadows. The app reports relative brightness in the image, which does not identify an incident light source. Observations are cleared on tracking loss or session changes. The app cannot predict an unsampled lighting result or certify calibrated light intensity.

## Compatibility and evidence

| Mode | Available guidance |
| --- | --- |
| Tracked AR with supported depth | World geometry, depth occlusion where confident, measured camera pose, optional image landmarks |
| Tracked AR without depth | World geometry, measured camera pose and optional image landmarks |
| Camera2 visual mode | Composition, supported orientation and local image evidence, clean capture |
| Instructional fallback | Interactive examples with ordinary capture where a camera is available |

## Device and validation

The Android emulator accepted the debug APK and launched the existing AR entry. ARCore returned FatalException and the application offered its Photo / Video fallback. Switching from dialogue to single subject exposed a pre-existing status reset that hid the fallback; the setup reset now preserves the camera failure state. No physical device was attached. World anchoring, depth occlusion, real-time rendering performance, and clean media under live AR guidance need physical-device testing.

The latest local JVM run passed 102 core tests and 142 app tests in each of debug and release (386 total). Tests cover geometry, pacing modes, tracking loss, adaptive waiting, corridor width, confidence-gated face and body geometry, lighting grid orientation, observed LightScout history, catalog coverage, native ABI fallback, Camera2 alignment and correction prioritization. Both debug and instrumentation APKs build successfully.

The existing MediaPipe 0.10.18 binary includes arm64-v8a, armeabi-v7a and x86 native libraries. The x86_64 emulator exposed a missing native library in both the previous face model and the new body model. The app checks process architecture and gracefully handles native loading failures; x86_64 landmark guidance remains instructional. On compatible Camera2 previews, the same worker and subject outline can operate during ordinary capture when analysis is available. Stream aspect mismatch suppresses the measured overlay.

The four instrumentation smoke tests passed after the fix on an isolated Android 37.0 x86_64 AVD. Camera characteristic enumeration and AR availability were exercised, and both landmark tests exercised their unsupported-ABI branches rather than executing model inference. The first instrumentation run failed on both native library loads, exposing the fallback defect. The successful final runner output was recorded in the local build directory.

The final emulator build also opened the clean Camera2 path from Wide Master, displayed the observed LightScout image grid, and started a silent recording with its preview guide visible. The emulator lost Android system services during the recording, so finalization and saved-media playback could not be verified for this run. Earlier clean-capture evidence remains historical.

## Remaining work

The implemented geometry and pacing use sensor measurements and instructional tolerances. Calibrated metric body geometry, directional lighting measurements, verified obstacle avoidance, real-device pose accuracy, rendering load, clean media verification with live AR, and novice usability trials still require physical testing or additional sensor evidence. The existing Camera2 path preserves ordinary capture independently of AR; synchronized world tracking during video recording remains unavailable. Specialized reference effects retain explanatory guidance.
