# Phase 2 · Spatial Frame Memory

## Workflow

In AR guide, wait for camera tracking and open **RECREATE**. Tap **Lock Frame** while composing. Move the phone sideways or rotate it, then use the displayed spatial correction and ghost. **Save analysis image** writes the current clean, reduced AR image to the local capture library. For full-resolution stills or video, use **Photo / Video → Recreate** and its manual **Shutter**. If AR is unavailable, the latter path offers visual matching directly from Camera2 preview pixels.

**References** lists saved frames, including after process restart. Select Open, Rename or Delete. Delete requires explicit confirmation. Use Live, Blend, Reference and the opacity slider to compare images. Drag a box in **Mark subject** to save a normalized region for localized feature matching. Haptic feedback can be enabled for stable alignment.

The guide continues to use its existing pose feed and shot coordinator. Recreate hides the guide controls and floor overlay while active. Motion takes and Frame Memory capture use separate controls. AR and clean Camera2 capture remain mutually exclusive.

## Data and storage

The version-1 serializable model stores an ID, name, creation time, reduced image dimensions, camera image timestamp when available, camera ID, native-image intrinsics for AR, tracked camera position and display-oriented quaternion, and optional cinematic context (scene, shot type/number, last reviewed take ordinal, scene setup and established legal side). Camera2 reference images have no AR pose or intrinsics. Manual subject regions use normalized coordinates, with no biometric identity. Descriptors are recomputed from the stored image when opened and cached for live matching.

Each reference is a private directory under `files/frame-memory/<uuid>/`, containing `reference.jpg` and `metadata.json`. The image is written before atomically replacing metadata; partial captures do not appear in listings. Unknown JSON fields are accepted for compatible version 1. Unknown schema versions, missing files and corrupt metadata are excluded. Renaming replaces metadata atomically; deletion removes the reference only after confirmation.

In AR, each acquired CPU image is checked against the frame timestamp. The corresponding camera pose and image intrinsics are copied while that frame is current. View-normalized corners are transformed into CPU image pixels and the three YUV planes are copied and immediately closed. The worker samples color into a preview-oriented image with a long edge of 320 pixels. Camera2 references use reduced TextureView pixels, with the texture timestamp when available. The ghost is a separate display layer. Saved JPEG and MP4 captures contain no UI overlay.

## Spatial alignment

A random coordinate-system identifier is created on each AR resume and invalidated when tracking is lost. Only reference and live positions with identical identifiers and TRACKING state are eligible. This conservative policy deliberately switches to visual alignment after interruptions even if ARCore later relocalizes.

Let camera-to-world quaternion q map local camera axes to the world, with +X right, +Y up and -Z forward. Compute the world position difference between the reference and live camera, then rotate by the inverse live orientation. Compute the relative quaternion as inverse(live) multiplied by reference, select the shortest representation and convert to an axis-angle vector. Choose the dominant local translation or rotation axis by tolerance-normalized magnitude. Positive local X means move right; positive local Z means move backward. Rotational instructions use the corresponding display-oriented camera axes. No metres are inferred from image-space motion.

Saved dialogue geometry can be checked against a same-session live camera using the existing ActionLine signed-distance function. The UI includes the saved side status separately. The stored shot and take context describe the frame's origin and do not verify current shot size or eyeline.

## Visual matching

OpenCV ORB was evaluated as a design reference. It combines corner features with oriented binary descriptors and Hamming distance. See [OpenCV ORB](https://docs.opencv.org/4.13.0/javadoc/org/opencv/features2d/ORB.html). This implementation uses a dependency-free Kotlin approximation because the project has an offline build and no OpenCV native runtime. It is not the OpenCV implementation.

- Reduced grayscale frames, corner gradient responses, spatial suppression, up to 160 feature locations and three patch scales.
- Intensity centroid orientation, 128 deterministic rotated pairwise pixel comparisons and Hamming distance.
- Descriptor distance at most 40 bits and nearest-neighbor ratio below 0.82, mutual correspondence and unique locations.
- Deterministic 250-trial two-point similarity RANSAC. Inlier distance is 0.024 of the long image edge. A candidate needs at least 10 inliers, at least 55% of matches verified, coverage at least 0.12 and RMS residual no greater than 0.025. Reject nearly collinear distributions and scale outside 0.6–1.6.
- Different known camera IDs or aspect ratios differing by more than 4% disable matching. The ghost remains available for manual comparison.
- An optional manually marked subject region is matched independently against the live features. Center and relative scale are inferred from its local similarity transform when evidence is sufficient. This is a region match, not semantic person detection or gaze tracking.

Similarity models translation, rotation and uniform scale in the image. It cannot recover physical camera motion, resolve general 3D parallax or identify subjects. A dominant planar surface may match while other scene content changes. Strong perspective changes, moving foregrounds, low texture, repetitive patterns and occlusion can reduce or invalidate evidence. The pipeline excludes homography and metric relocalization. Visual instructions ask the user to align details, size or rotation.

## Score, confidence and stability

Each applicable component contributes its weight times exp(-0.20 × e²), normalized over the sum of available weights and rounded to an integer percentage. The dimensionless error e is defined as follows.

| Component | Weight | Normalization |
| --- | ---: | --- |
| Spatial position | 30 | Translation magnitude / 0.05 m |
| Spatial orientation | 20 | Rotation magnitude / 4° |
| Visual geometry | 30 | Maximum of image-center displacement / 0.06, absolute log-scale / 0.10 and rotation / 7° |
| Marked region | 20 | Maximum of normalized center displacement / 0.06 and absolute log-scale / 0.10 |

At least reliable global visual or same-session spatial evidence is required. Missing metrics are excluded rather than scored zero. Every available component must have e ≤ 1 for an aligned result. When pose is within tolerance but reliable visual evidence disagrees, the UI reports mixed confidence and scene differences. Spatial-only aligned feedback explicitly labels visual evidence unavailable. Visual-only feedback is limited confidence and cannot establish metric position. Mixed-source scores and different component sets are not directly comparable. These are experimental thresholds, not a calibrated probability or scientific precision claim.

Grey is insufficient evidence, amber requires correction, green marks stable available alignment. A correction repeats before changing the displayed sentence. Alignment must remain within tolerance for 600 ms, with gaps above one second resetting stability. The watchdog clears a stale alignment after 1.5 seconds. Haptics are opt-in; the shutter is manual.

## Performance and device validation

One worker performs image conversion, feature extraction, matching and image writes. A busy worker drops live frames. The cached reference is reused and live requests are spaced at least 200 ms apart, 500 ms under moderate thermal load and suspended at severe thermal load. A frame lock remains an explicit user action. The AR renderer copies only the acquired image buffers and closes them immediately. Camera2 obtains a reduced bitmap via TextureView on its UI callback. Debug Logcat tag `FrameLock` reports worker elapsed milliseconds, including conversion and matching. The target is 5 updates per second; profile UI readback, AR copy cost, CPU, memory and thermal behavior on physical phones before shipping.

No native ORB, face detector, automatic capture or continuous AR/recording integration was added. Camera2 preview references are reduced and cannot certify the final full-resolution exposure/crop. AR analysis saves are intentionally reduced JPEGs.

## Reproducible testing

1. In AR guide open Recreate and lock a reference. With a continuous tracked session, move about 30 cm left, observe the opposite correction and return. Rotate yaw, pitch and roll separately and check signs.
2. Reposition, align, save an AR analysis image and inspect Review. Check the ghost is absent from saved pixels.
3. Restart FrameLock, reopen the reference and verify no metric instructions appear for the old session. Test visually matching the same composition.
4. For a full-resolution photograph or video, use Photo / Video → Recreate. Lock, move, align and use Shutter. Test low texture, occlusion, different scenes, lens or aspect changes, darkness and backgrounding.
5. Mark a region, rename the reference, restart, reopen and verify the subject region is retained. Delete it using the confirmation and verify it no longer lists.
6. Run the existing continuity replay fixtures and compare recorded pose/gyro counts. Ensure clean camera capture and AR guidance remain separate.

Physical-device validation of same-session tracking, metric correction, real scene visual alignment and sustained latency is pending. The isolated emulator test uses virtual camera pixels only; it cannot establish real-world pose or performance.

### Recorded validation

- All 102 core and 59 app JVM tests passed, including 11 new tests. Debug APK assembly and release Kotlin compilation passed.
- Android API 37 x86_64 virtual rear camera. The existing AR session failed to initialize, and Camera2 visual recreation remained available.
- Locked a virtual scene and observed 100% visual match with limited confidence and 57/68 verified matches. After force-stopping the process and reinstalling the updated APK, the same reference opened and reported 42/49 verified matches with limited confidence. The shutter saved a 104,697-byte JPEG and opened media review.
- Debug work times during the first observations were 389–445 ms after initial startup. Eight consecutive warm observations after reopening were 51, 53, 55, 61, 63, 65, 80 and 92 ms. These include worker processing but exclude Camera2 bitmap acquisition, UI display latency and idle throttle time. They are local emulator observations, not phone benchmarks.
