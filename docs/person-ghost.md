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

The physical acceptance checklist is to lock a person in close-up, two-shot and over-the-shoulder templates, confirm transparent background and slot selection, capture a photograph with the overlay displayed, inspect the saved media for any overlay pixels, and measure latency, FPS and thermal behavior. Segmentation quality and false-green rate remain unmeasured.

## Stability, geometry and spatial placement

The controller now predicts each track with a constant-velocity state and scalar Kalman updates, applies One-Euro smoothing and chooses a global assignment for the two slots. The only appearance tiebreaker is a coarse HSV histogram of the clothing region. An ambiguous assignment does not report a match, and a track expires after 1.5 seconds. The lock gate requires visible facial pose and blendshape evidence, open eyes, relaxed mouth, limited yaw/pitch, image sharpness and acceptable clipping. The thresholds are provisional until calibrated on the test phones.

The cutout uses a radius-8 guided alpha filter with an RGB-derived luminance guide and extra hair feathering. Refreshing a still-tracked subject at the same captured position can blend the old and new alpha; replacing a person creates a fresh mask. Per-slot sampled background luminance controls opacity and edge contrast.

Five face landmarks provide a closed-form similarity fit, including scale, rotation, affine translation and residual. Camera instructions use centroid displacement and the fitted scale and angle. The image-space result combines with the three head angles, a five-sample median, hysteresis and a 400 ms confirmation. Full-body shots also compare visible body segment proportions and shoulder tilt; a missing body signature cannot confirm a match. The body model runs at most twice per second during full-body tracking and is skipped at elevated thermal status.

When Camera2 calibration and same-clock gyroscope samples are available, the preview applies a pure-rotation homography to the guide. The camera frame timestamp selects interpolated sensor orientation. Missing calibration, timing gaps, front-camera mirroring and incompatible stream aspect ratios limit stabilization to ordinary screen guidance. Translation and parallax are not corrected by this homography. Distance suggestions assume a nominal face height of 0.22 m. Close placements below 0.8 m prompt the user to consider stepping back and zooming.

AR guide offers the Person Ghost toggle for supported person shots. A lock uses the current tracked camera and display projection to estimate a target face position along the selected slot ray. ARCore creates an actual anchor at the estimated billboard center. The render thread reads its position each frame and draws the premultiplied alpha texture in the existing GLES preview. Anchors and textures are discarded when slots change, the mode clears, or tracking sessions change. Two-person slots and their expected yaw mirror for the alternate continuity side. The billboard is an instructional placement based on nominal face height, rather than a measured subject mesh. Centre depth is shown separately when confident and relevant to a central slot. Full spatial alignment is not certified by the billboard.

### Additional scheduling and validation

| Operation | Scheduling | Thread | Local phone measurements |
| --- | --- | --- | --- |
| Motion/clothing association, similarity and head pose | Each accepted frame | Ghost worker | Pending |
| Guided alpha refinement | Lock or refresh only | Ghost worker | Pending |
| Full-body pose check | At most 2 Hz, subject to thermal gating | Ghost worker | Pending |
| Gyro integration and preview homography | Sensor events and timestamp-matched preview frames | UI | Pending |
| AR image copy and anchor updates | Throttled image copy; anchors updated on tracked render frames | GL and ghost worker | Pending |
| AR billboard texture upload and rendering | Upload on new cutout, draw on tracked frames | GL | Pending |

The full JVM build passed 102 core tests and 153 app tests per variant, 408 executions with zero failures. Six advanced regression tests cover crossover and ambiguous assignment, mask filtering, lock-quality rejection, similarity, head angles, timestamp gating, synthetic pan sign, billboard reprojection and continuity mirroring. The debug APK assembled successfully.

Real body inference, segmented subject quality, mask boundary accuracy, two-person re-identification through occlusion, physical gyro calibration and pan error, anchor drift, render performance, thermal behavior and clean saved-media inspection on the three phones remain pending. The x86_64 emulator uses the existing native-ABI fallback; an ARM device is required for actual MediaPipe inference. No physical performance numbers or accuracy guarantees are asserted.

## Pose Ghost — real-view scan

After a normal Camera2 lock, the optional scan tracks the same subject and requests head turns into 0°, ±30° and ±60° bins with an 8° tolerance. Two consecutive quality-accepted observations trigger the existing high-resolution crop and segmentation on the next accepted frame. The scan allows yaw up to 70° with the blink gate relaxed beyond 40°. Frontal locks retain their original quality thresholds. A frontal capture and one 30° side capture satisfy the basic scan; the remaining bins are optional. Skip keeps the captured views, and Rescan lets the user repeat the scan for either slot. The thermal gate pauses the scan and its timeout rather than accepting stale observations.

Each view stores its own cutout, crop-space landmarks, mask, face anchor, height and measured yaw/pitch. The initial bitmap is retained, additional views are capped to 720 px long side, and the controller retains at most five views per subject within a 24 MiB bitmap budget across both slots. Redundant yaw views are evicted first. Mirroring is a Canvas transform with reflected anchors and swapped landmark pairs, avoiding duplicate mirrored bitmaps. Clear, replace, rescan, lifecycle close and discarded results recycle the owned bitmap references. No capture is written to disk.

The Camera2 overlay chooses the closest useful real or mirrored capture, prefers an actual view when its angular error is within 8° of the mirror, and uses linear interpolation for bracketing views. Five crop landmarks align the secondary image to the primary before a crossfade. A closest-angle label appears when the selected angle is more than 15° from the target, and mirrored selections carry a label. A yaw arc shows the remaining head turn. These are flat photographic approximations and may exhibit ghosting or imperfect contours. The existing spatial AR billboard still uses its original cutout; the new scan applies to the Camera2 person guide.

The pose and eyeline code share the same head-yaw extraction function. Five additional JVM tests cover view selection, mirroring and landmarks, memory eviction with fake resource handles, scan gating and timeout, and synthetic yaw matrices for -80° through +80°.

| Measurement | Result |
| --- | --- |
| Scan completion time and bin acceptance rates | Not measured — pending phone validation |
| Head-angle accuracy and crossfade quality | Not measured — pending phone validation |
| Draw latency, bitmap peak memory and thermal session | Not measured — pending phone validation |
| Robustness with hair, glasses, backlight and multiple subjects | Not measured — pending phone validation |

Debug unit tests and the APK build passed using the cached Gradle distribution. The textured face mesh, reference skeleton and neural experiment are subsequent checkpoints; no device performance or mesh quality measurement has been performed.

## Pose Ghost — textured face mesh

The Camera2 guide now has a face-only mesh approximation on Android API 29 and later. It loads the unmodified MediaPipe canonical OBJ (468 vertices and 898 triangles) from the app assets, with the Apache 2.0 license and upstream source in the asset notice. The lock and scan captures retain up to 478 normalized crop landmarks and the facial transformation matrix; routine tracking does not retain those arrays. The mesh uses the first 468 landmarks as texture coordinates into the existing cutout. No additional model or dependency is needed.

The projection uses the generic canonical head coordinates, rotated by the target yaw, pitch and roll in Ry × Rx × Rz order with positive yaw toward screen right. The unrotated face height sets the scale. It culls back-facing triangles from both the source and target viewpoints, sorts the remaining triangles by depth, and feathers boundary vertices. The nearest captured head supplies hair, ears and outline, with one or two photographed textures blended over the face. Mirrored selections use reflected projection with the original texture; the mirrored-view label remains visible.

The mesh enters over 150 ms and tapers across the final three degrees before the 38° yaw-distance limit. At or beyond the limit the guide uses the existing captured-view method and reports the closest angle. Additional source textures outside that limit are omitted. Rear-view slots, spatial AR, devices below API 29, missing landmark data and thermal pauses use the existing guide. The mesh is an approximation using generic geometry; hair, ear position, occluded areas and likeness across large head turns may remain inaccurate. The Canvas overlay never feeds the camera encoder. Landmark arrays and geometry remain in memory with the existing captured views.

Debug builds expose **Check face mesh** in the Camera2 Person Ghost panel after locking a subject and ending the optional scan. The action uses the existing analysis worker to render each locked subject's ghost into a temporary 480 × 480 bitmap at 0°, 10°, 20°, 30°, 40°, 50° and 60°. A separate IMAGE-mode Face Landmarker compares detected yaw and absolute error with the target. Results appear in a dialog and FrameLock log, with unavailable angles or detection failures reported as Not verified. The temporary bitmaps are recycled and nothing is saved or transmitted. A thermal limit stops the sweep.

Unit tests cover the bundled OBJ topology, yaw/pitch/roll sign and projection, mirrored positions and back-face culling, source selection, and the gate/opacity ramp.

| Measurement | Result |
| --- | --- |
| On-device textured mesh rendering and API compatibility | Not measured — pending phone validation |
| Closed-loop yaw error for each subject and target angle | Not measured — pending phone validation |
| Mesh draw time, peak memory and sustained thermal performance | Not measured — pending phone validation |
| Hair, ears, glasses, occlusion, backlight and two-person results | Not measured — pending phone validation |

The canonical head is generic; a personalized metric mesh is an optional future enhancement. The next checkpoint is the body reference skeleton.

Verification: 102 core tests and 168 app tests per variant passed (438 JVM executions, zero failures/errors). The debug APK assembled successfully using the existing cached Gradle 8.14.9 distribution and JDK 21; repository Gradle files and versions are unchanged.

## Pose Ghost — body pose reference and guidance

The Camera2 Person Ghost panel for full, medium-wide, cowboy and environmental-portrait shots now includes a full-body skeleton. The existing Pose Landmarker Lite returns its 33 normalized landmarks with visibility and presence alongside the previous body geometry. Points below the existing 0.65 confidence thresholds or outside the image are omitted from the visible skeleton.

After locking one person, the **Relaxed arms** preset preserves the captured torso, stance and measured arm lengths while positioning the elbows and wrists down beside the body. The skeleton is drawn as a thin line and joint overlay anchored to the shot's face slot, scaled using the person's captured body-to-face height ratio. **Pose reference** lets the filmmaker choose an existing Frame Memory photograph. The existing worker reads a bounded bitmap, runs the Pose Landmarker in IMAGE mode once, rejects incomplete or ambiguous poses, and recycles the bitmap. Only target landmarks and the body signature remain in the in-memory ghost state. A failed selection retains the previous target and reports the reason. Clear, replace and close release the reference state. The original Frame Memory photo is read-only.

Live evaluation compares the existing body signature with eight image-plane limb directions (upper arms, forearms, thighs and lower legs). The pose is aligned when the body signature matches, mean limb error is at most 15° and maximum limb error is at most 25°. When joints differ, the panel reports the measured errors and a directional instruction for the most divergent limb, preferring a proximal joint when its error is within five degrees of the largest error. Directions refer to the visible screen side. The skeleton follows the existing gyro homography and the rule compares against that same projected target. The green match still requires the existing face/position alignment and hold time.

Missing limbs, partial bodies, multiple detected faces, a pose whose nose does not correspond to the tracked face, stale data or thermal gating return Not verified. Live body observations are at most 2 Hz and expire after one second. Pose inference pauses at thermal status 2 or higher; lock/scan capture and reference inference share the same worker and sampling gate. The original Camera2 cutout remains photographic and the skeleton is an image-space framing cue. No synthetic person image, limb warp, biometric identifier or new persisted pose file is produced. AR guide behavior and the capture output surfaces are unchanged.

Seven additional JVM tests cover retention of all landmark observations, confidence rejection, scale/aspect/translation invariance, directional prompts, incomplete evidence, measured-length presets, screen projection and gyro mapping, body association and timing/thermal limits. The full JVM suite passed 102 core tests and 175 app tests per variant (452 executions, zero failures/errors). The debug APK assembled successfully with the existing cached Gradle distribution and JDK 21. No Gradle files or dependency versions changed.

| On-device evaluation | Result |
| --- | --- |
| Full-body landmark accuracy and limb guidance | Not measured — pending phone validation |
| Reference selection and skeleton overlay on physical preview | Not measured — pending phone validation |
| Occlusion, seated subjects and camera mirroring | Not measured — pending phone validation |
| Pose inference latency, thermal response and frame rate | Not measured — pending phone validation |
| Saved-media inspection with the body guide active | Not measured — pending phone validation |

The body cue provides 2D directional guidance; camera viewpoint and foreshortening can affect the measurements. The neural head-pose experiment remains a separate checkpoint and requires physical-device measurements before adoption.
