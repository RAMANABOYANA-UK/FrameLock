# FrameLock demonstration and phone validation

## Current branch validation

The merged-base run used the main archive at b16e5ef. Only three Markdown files came from 85443b0. The app uses offline script planning. No physical phone measurements were taken.

|Gradle task|Executed|Failures|Errors|Skipped|
|---|---:|---:|---:|---:|
|:app:testDebugUnitTest|182|0|0|0|
|:core-continuity:test|102|0|0|0|
|Total|284|0|0|0|

Debug lint reported 0 errors and 97 warnings. Both test tasks were forced to rerun with cached Gradle 8.14.9 and JBR 21. Counts exclude release JVM and instrumentation tests. The [shot catalog](../README.md#shot-guide-by-library-id) identifies 16 Live, 43 Framing guide and 12 Reference entries. Debug replay, the café still sequence and illustrated camera paths are demos only.

The minified release assembled successfully. A local copy signed with the debug key installed on a Pixel 8 API 37 emulator. ADB reported a successful cold launch of StudioActivity and a subsequent check found it resumed with a running process. This covers startup only. Camera, ARCore, MediaPipe and saved project playback still need physical checks.

## File inventory

- The two tracked shot_library.json files have identical contents. Android reads the asset and JVM clients load the core-model resource. Keep both.
- OkHttpScriptTransport.kt has no active app caller after cloud planning was removed. The proxy directory is standalone. Both remain available for future integration.
- The frontend and visual intelligence reports are historical. CANDIDATE_RESULTS.md and tests-green.png record earlier runs. Use the counts above for this branch. No docs/phase*.md files were present.
- Reference copy 85443b0 supplied only phone-validation.md, frontend-verification.md and visual-intelligence-audit.md. No Kotlin files were imported.

## Historical emulator observations

The earlier Nord 2T report confirmed active ARCore tracking but reported zero collected pose and gyro samples. No current physical device is attached. Android version, physical camera latency, thermal observations and regression pass/fail results therefore remain pending for that phone, the Moto Edge 50 and Galaxy S23.

| Scenario | Emulator evidence | Physical phone |
| --- | --- | --- |
| JPEG and video playback | Passed short capture/review trials on Pixel 8 AVD, API 37 | Pending |
| Demo → real camera | Passed, Wide Master selected and camera ready | Pending |
| AR axis lock and movement | ARCore session creation failed on emulator | Pending |
| LightScout and photo review | Passed observed samples and photo comparison | Pending |
| Microphone and five-take stress test | Not exercised for current build | Pending |
| Frame Memory and mixed aspect export | Current changes need device verification | Pending |
| Airplane mode and release build | Current phone test pending | Pending |

See the measured emulator timings in [compatibility.md](compatibility.md). Historical results below describe earlier revisions.

The older tests-green.png screenshot is historical. Current counts come from Gradle XML reports.

## Short demo

1. In the debug app select **Setup → Test actors → Lock from master**. Explain that these are reproducible pose samples. Tap **Start take → Crossing walk** and let it finish. Show the map, amber approach, sustained crossing and the event times. Tap **Keep as intentional** and verify the event remains visible.
2. Close review. Choose **Photo / Video**. Point out the explicit separation from AR. Take a photo, inspect it and tap **Retake**. Switch to **Video**, record a short move and stop. Play the clean clip, then browse back to the photo.
3. On a supported phone, **Reset** and tap actual floor locations in AR guide. Wait for refinement before locking. Repeat the boundary move with real tracking. Show grey on loss of evidence. Only describe this part as live AR after seeing tracked poses.

## Historical results from the reference copy

- **Automated** — 92 core-continuity and 58 app JVM tests passed with zero failures, errors or skips. Core-model has no standalone test sources. Ten new tests exercise allowed transitions, teardown, stream selection, storage budget, rotation, warning timing, haptics, tracking recovery, relative timestamps and baseline-only evidence. Debug assembly and release Kotlin compilation passed. The debug APK signature verified and the app installed.
- **Build environment** — Windows with JBR 21. The workspace already selected Gradle 8.14.9 locally. No Gradle edits are part of this branch. A separate offline build using the checked-in 8.10.2 distribution stopped at Foojay plugin resolution before compilation. CI and fresh dependency resolution are unverified.
- **Emulator** — Android API 37 x86_64, virtual rear camera, isolated read-only instance. After an initial system UI timeout, reduced the virtual display to 540 × 1200. Verified preview, 1280 × 960 JPEG capture and review, retake, 720p video profile with a 30 fps target, silent MP4 recording, timer, stop and playback. Review reported a 9.885-second test clip. A second recording interrupted by Home produced a readable 3.589-second clip. Camera service reported no active clients after exit. The final build also saved video after microphone denial. These durations are media metadata, not throughput measurements.
- **Replay** — Desktop emulator, no live tracking. The crossing fixture recorded 401/401 tracked CSV poses and zero gyro samples as expected. The review showed approach at 4.425 s and crossing confirmation at 5.400 s. JVM tests exercised the good walk, recovery and intentional override.
- **AR and physical hardware** — ARCore session creation raised `FatalException` on the emulator. Actual AR-to-Camera2 handoff was not exercised. No physical device was attached. A prior Nord 2T report of missing samples remains unconfirmed on this build. Microphone fidelity, 1080p, thermal load, FPS, real pose drift, anchors, depth, floor overlays, lighting threshold and vibration all require hardware validation.

## Phone checklist

Record phone, OS, camera ID, ARCore version, build revision, light conditions and observations. For debug traces use `adb logcat -s FrameLock:I`. Use consenting subjects or test objects. Keep media on the phone.

| Scenario | Procedure and acceptance evidence | Phone result |
| --- | --- | --- |
| A · Legal dialogue | Mark two floor positions at least 30 cm apart. Lock from more than 25 cm on the safe side. Stay more than 47 cm away for 5 s. Confirm a green border, growing tracked and gyro counts on a gyro phone, identical stop and snapshot counts, and a passing line. | Pending |
| B · Intentional crossing | Approach within 35 cm, cross by more than 2 cm for at least 150 ms, then recover beyond the deadband. Check one pulse per violation, timestamps and override. Repeat with vibrations disabled. Cover the camera to exercise tracking loss. | Pending |
| C · Single portrait | Reset into single mode. Tap once, observe refinement and lock. Verify no line score. Switch to photo, check portrait orientation, save and retake. No face verification is expected. | Pending |
| D · Displaced recreation | Lock a reference, displace the camera, test alignment and restart. A new AR session must not compare old world coordinates without relocalization. | Pending |
| E · Dolly | Choose a single-subject dolly shot. Move at least 0.5 m toward the subject with deliberate lateral drift over 0.3 m. Compare advisory feedback with a straight take. Verify tracked coverage. | Pending |
| F · Interruption | Record for 5 s, send app Home, resume and check Review. Verify a playable finalized clip or an explicit failure. Repeat during startup, with low storage, microphone denied, camera denied and another app using the camera. Repeat guide → capture → guide ten times. | Pending |

Before calling a device ready, verify A, B, C, E and F, plus the [performance protocol](compatibility.md). A successful replay does not certify a phone's sensors.
