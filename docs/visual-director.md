# Visual Director

## Camera paths

The Phase 6 launcher already passed a floor scene to the AR renderer. Spatial practice used tracked ARCore matrices and a fixed 45-degree arc. Camera2 capture used a separate TextureView and a manually selected Compose grid, initially off. Selecting a shot did not select a visual target. During recording the AR session releases camera ownership. Frame Memory already supplied a real adjustable reference.

Use Create → Quick Camera for live composition. Settings controls opacity, smart profiles, composition overrides, pose and technical tools. Select a lesson and Try this shot for its automatic guide. Tap textured detail to follow a patch, then hold to clear the selection. The box shows sampled detail. The white outline is an example. A tick refers only to the named measurement. Manual shutter remains available.

For world motion choose a supported movement lesson → Spatial Director → Practice. Mark the subject on a tracked floor and confirm the starting position. Select 90°, 180° or 360° in orbit setup. Follow the white rail. Blue-grey marks completed sections, cyan the measured trail and amber a correction. The starting grid has 25 cm spacing. The trail retains up to 100 positions spaced over 3.5 cm apart. Pro adds the paths to the map. Reconfirm the start after a tracking interruption. Always check behind you before stepping back.

## Guide catalog

The executable mapping in `vision/VisualGuide.kt` covers all 71 library IDs. Tests reject unassigned entries. Camera2 drawings use preview coordinates. Spatial rehearsal uses the floor anchors, camera pose and GLES projection. A projected camera frustum indicates goal orientation. Depth masking remains optional. No shared AR and encoder stream combination has been validated. Recording uses Camera2, and its animated corridors and circles are explicitly examples. No spatial position is inferred from a video recording.

| Family | Target and evidence | Fallback |
| --- | --- | --- |
| Face, portrait, full body, shoulder and dialogue | Head, eye, shoulder and framing patterns. On supported cameras use a detected face center, or select texture. | Generic outline |
| Product, food, insert, macro | Central box and axis. Readiness requires selected detail, focused AF state, low clipping and recent gyro stability. | Manual framing |
| Landscape, architecture and angle | Gravity roll against level or intentional Dutch tilt, with verticals and horizon guides | Static lines |
| Composition and formats | Intersections, symmetry, safe areas, ratio and layer guides | Manual choice |
| Pan, tilt and whip pan | Gyro rotation from preview or recording start. Tilt also checks roll. AR rehearsal checks translation. | Animated example |
| Dolly, push, pull, arc, truck, tracking and pedestal | AR corridor, radius or elevation relative to a tracked start. Tracking is lateral camera motion. | 2D example |
| Static and handheld | Gyro movement | Reference reticle |
| Specialty and optical effects | Demonstration only. No verification of zoom, high speed, long exposure or drone motion | Instructional lesson |

## Measurements and limitations

The analysis worker samples processed luma into a 6912-cell preview grid with center cropping, rotation and front mirroring. Common camera zoom is already in the stream. Different stabilization crops and device-specific output transforms still require hardware checks. A 9 × 9 patch search rejects low contrast, ambiguous matches and large changes. This cannot identify objects or verify body landmarks. Face metadata requires matching frame timestamps. Missing or stale image evidence clears the measured marker after 650 ms. Normalized center error enters alignment at 0.045 and leaves above 0.065. Relative gyro turns drift. A tick does not rate artistic quality.

LightScout highlights the sampled center, cyan shadows at or below 15 and striped highlights at or above 240 on the processed 8-bit scale. Detail highlights horizontal luma differences over 52 as a texture aid. The histogram uses 32 bins. LightScout's observed position map remains available in AR. No physical light direction or unseen lighting is inferred.

## Compatibility and verification

| Platform | Result |
| --- | --- |
| Android 17 API 37 emulator | Camera2 preview, automatic grid, portrait guide and tap selection exercised. No measured AR performance. |
| Tracked ARCore with depth | World routes with confidence-gated occlusion. Physical verification pending. |
| Tracked ARCore without depth | Same paths without masking. Physical verification pending. |
| Camera2 without analysis | Static and animated examples, sensor cues if present. No image-based success. |
| Moto Edge 50, Galaxy S23, Nord 2T | No physical devices connected. Camera stream compatibility, drift, face metadata, front mirroring and thermal performance pending. |

Run `./gradlew test :app:assembleDebug`. Verify on phones by capturing a portrait, practicing dolly and orbit, comparing LightScout samples, disabling optional tools and reviewing both JPEG and video without guides. Check fast turns, dim scenes, paused tracking and long recordings. The overlay is a Compose sibling of the preview. Only camera surfaces are passed to JPEG and MediaRecorder.
