# Person Ghost

## Camera2 cutout checkpoint

Person Ghost is an optional preview overlay for a selected person-based shot. From a close-up, portrait, full-body, two-shot or over-the-shoulder shot, open Photo / Video and tap Ghost. Tap a visible face to capture the corresponding transparent person sticker. Two-person templates allocate A then B. Clear deletes the in-memory references and Replace selects a slot to capture again.

The provided shot templates define face size, position and expected yaw. Sticker placement preserves the original aspect ratio and places the captured face at the template anchor. Rear-facing slots use a silhouette and remain unverified. Green requires fresh position, size and yaw evidence, passing the template's hysteresis threshold continuously for at least 400 ms. Missing or ambiguous evidence cannot turn a slot green. Basic spatial correspondence is intentionally conservative; reliable person swapping requires the later tracking work.

## Architecture and privacy

The ghost package contains GhostTemplate, PersonCutout, GhostMath, PersonGhostView and PersonGhostController. Camera2 provides the existing TextureView. The controller samples its display-oriented pixels only while the camera is ready, passes one owned bitmap to a single worker and discards stale results via a generation token. The captured stickers remain in activity memory and are recycled when cleared, replaced or closed. There is no face recognition, embedding, disk storage, or image transfer.

The overlay is a separate View inside the preview FrameLayout. CaptureEngine continues to receive only Camera2 preview, ImageReader and recording surfaces. The overlay is never passed to the camera recorder or photo output. Frame Memory and LightScout disable the person ghost. Alignment monitoring pauses while capturing and the controller closes on pause/destroy.

## Model and scheduling budget

| Operation | Scheduling | Thread | Measured latency |
| --- | --- | --- | --- |
| TextureView copy | Up to 5 Hz, 480 px long side; 960 px when locking | Main | Pending phone measurement |
| Face Landmarker VIDEO | One accepted frame, at most 3 detections to reject ambiguous scenes | Single ghost worker | Pending phone measurement |
| Pose Landmarker Lite | Full-body locking only, uses visible body bounds | Same worker | Pending phone measurement |
| Selfie multiclass segmentation | Lock only, bounded crop | Same worker | Pending phone measurement |
| Sticker composition and alpha edge | Preview redraw | Main | Pending phone measurement |

At thermal status 2 or 3, the intake rate is halved to at most 2.5 Hz; at status 4 or above, the ghost pauses and the status explains why. Timing logs for detection and segmentation are emitted only in debug builds. No benchmark numbers are claimed for the Moto Edge 50, Vivo T1 5G or Vivo Y33.

The official 256×256 selfie multiclass model is bundled unmodified as an uncompressed TFLite asset. Its published SHA-256 is `c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0`; the locally downloaded asset matched it. The model class order is documented by Google and the Apache-2.0 model card. [Model details](https://developers.google.com/edge/mediapipe/solutions/vision/image_segmenter#multi-class-selfie-segmentation-model) · [Model card](https://huggingface.co/litert-community/MediaPipe-ImageSegmenter-Selfie-Multiclass). Android packaging marks TFLite assets as uncompressed.

## Validation and next checkpoint

The debug APK builds and testDebugUnitTest passes 147 tests, including five new tests for shot slots, unverified yaw, geometry, ambiguous taps, assignment, crop bounds and thermal pacing. The full JVM suite also passed (102 core and 147 each for app debug and release; 396 executions total).

Physical validation is pending. The connected x86_64 emulator architecture lacks the pinned MediaPipe artifact's native library, and the ghost toggle reports this limitation rather than attempting inference. No Moto Edge 50, Vivo T1 5G or Vivo Y33 was connected.

The physical acceptance checklist is to lock a person in close-up, two-shot and over-the-shoulder templates, confirm transparent background and slot selection, capture a photograph with the overlay displayed, inspect the saved media for any overlay pixels, and measure latency, FPS and thermal behavior. Segmentation quality and false-green rate remain unmeasured. The later stability, similarity transform, gyro world-lock and AR billboard stages have not been started.
