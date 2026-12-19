# FrameLock · Phase 1 architecture and audit

## Decision

A rehearsal and a clean camera take have different evidence. The guide records measured spatial motion. The camera records pixels and optional audio. The user switches explicitly. No camera clip inherits the last rehearsal's grade, timestamps or actor locations.

| Area | Existing path and constraints | Phase 1 decision |
| --- | --- | --- |
| Continuity Intelligence | Pure Kotlin `ActionLineMonitor` has spatial hysteresis. The first negative distance can switch its state immediately. | Preserve the engine contract. Require sustained evidence before the visible red warning and optional haptic. |
| Motion Director | Pose, pitch, distance, path and gyro rules operate on sensor data. A planned movement alone proves nothing. | Keep the existing shot-specific rules. Keep extra checks advisory. |
| Intelligent Take Review | The coordinator snapshots poses, gyro, depth and optional face observations. Wide-master scoring has historical baseline credit. | Show only measured line points on sensor takes. Add pose coverage and transition times. Give clean media a separate local player with no continuity grade. |
| Frame Memory | No persistent reference or relocalization system. | Deferred. A stored camera position cannot be compared across unrelated AR sessions. |
| Library and script | JVM resource and Android asset contain the same 71 entries. The UI selects planned shots, not all library entries. | Preserve the two loaders and the script schema. Only the optional text proxy uses the cloud. |
| CI | Java 17 workflow runs core continuity and app debug JVM tests. | Existing tasks pick up new tests. APK assembly and device checks are still separate. |

## Camera ownership

1. `ArActivity` owns the GL preview while foregrounded. `ShootingSession` keeps the same AR session across Activity recreation. Each GL update feeds anchor refinement, camera pose and optional centre depth. Camera background and floor guides are drawn to the display. The gyro is active during live guidance or a live sensor take.
2. The capture button is disabled during sensor recording. Navigating to the opaque capture Activity pauses the GL view, unregisters sensors and pauses AR. ARCore is optional in the manifest. An AR installation or session failure does not remove access to clean capture.
3. `CaptureActivity` needs foreground state, permission and an available texture. `CaptureQueue` reserves the camera before posting work. Camera2 callbacks, JPEG writes and recorder finalization share a worker. Late callbacks check ownership and state. The UI ignores updates from obsolete engines.
4. The photo session has a display surface and JPEG reader. Video starts in preview, then configures a record session with the display and a separate encoder surface. No GL readback, screenshot or UI layer is used as a media source. Sensor rotation is carried in JPEG orientation or the MP4 orientation hint.
5. Stop, camera interruption and pause invalidate the engine. An active recorder attempts finalization. The camera queue stays reserved until Camera2 reports closure. AR resume waits for that release. The capture Activity retries a pending close for up to five seconds, then offers Retry. Actual HAL release latency is device-dependent.
6. `LocalMedia` stages writes in private storage. Successful files are renamed only after a nonempty write and, for video, a readable video track and positive duration. An abrupt process kill can leave an unpublished partial file. Retakes preserve completed files. The review Activity decodes sampled photos off the UI thread and pauses video in the background.

## Why separate capture

The current AR session uses a GL camera texture and ARCore owns capture requests. SharedCamera would require a differently constructed session, camera callbacks wrapped by ARCore, support for its mandatory surfaces plus the selected encoder stream, and timestamp alignment across the video, gyro and pose log. No tested device matrix exists for these combinations. A second independent camera open during AR would compete for the same hardware. See [ARCore camera sharing](https://developers.google.com/ar/develop/java/camera-sharing) and [Android camera stream combinations](https://developer.android.com/media/camera/camera2/multiple-camera-streams-simultaneously).

## Evidence and performance risks

- The camera convention is metres in XZ, Y up, yaw zero toward −Z and positive toward +X. Depth describes the surface under screen centre. It cannot identify an actor. Depth and confidence images are closed within the frame.
- A live warning requires the existing signed legal distance to be more than 2 cm across for 150 ms. Gaps over 500 ms, a lost pose or reversed time reset pending confirmation. The monitor's 12 cm recovery deadband still applies. Timestamps describe observed transitions. Review can backdate a crossing to its first measured sample. Tracking loss always removes the green indicator.
- Pose timelines are in memory and are relative to the first take sample. The take timer includes lifecycle interruptions. Neither a tracked sample fraction nor a span proves complete wall-clock coverage. The existing analyzer evaluates tracked poses, so a long gap may affect path or crossing estimates.
- The GL thread still acquires depth and runs hit tests. The UI receives every pose, copies recent motion samples and evaluates rules even though it redraws at most five times per second. Profile both queues before introducing visual inference. Keep model loading and decoding out of the preview thread.
- The MediaPipe benchmark runs on local videos independently. The model is not bundled here. Head orientation does not establish gaze. There is no live face assignment, identity recognition or media upload. The proxy worker validates text and holds the provider key server-side. Treat any client token as extractable.
- Preview alignment, sustained frame delivery, camera handoff under load, thermal behavior and the Nord 2T sampling report remain physical-device checks. See the [validation protocol](phone-validation.md).
