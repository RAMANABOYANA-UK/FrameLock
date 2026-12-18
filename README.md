# FrameLock

**The continuity-aware camera** · Every shot remembers the last.

Changing camera position between cuts can reverse the apparent relationship between two people. FrameLock locks a legal side from a master shot, follows the phone relative to placed subjects and shows when a move threatens that relationship. A sensor take records evidence for review. The bundled library has **71 shots** including **16 LIVE**, **43 FRAMING_GUIDE** and **12 REFERENCE** entries.

FrameLock has two separate camera paths. **AR guide** uses spatial tracking for rehearsal, motion feedback and timed continuity review. **Photo / Video** opens the rear camera for clean JPEGs or H.264 MP4s, with optional microphone audio. Switching to capture pauses AR. A saved clip has no synchronized tracking, camera overlays or continuity score.

**RECREATE · Frame Memory** saves a reference image locally, supports ghost comparison and measured alignment. Open Recreate in the AR guide for same-session metric guidance or inside Photo / Video for visual-only recreation and clean full-resolution capture. Tap Lock Frame, move, then follow the correction and compare the ghost. Saved references can be reopened, renamed, marked with a subject region and deleted after confirmation. [Frame Memory architecture, score and demo](docs/frame-memory.md).

[Demo and phone checklist](docs/phone-validation.md) · [Architecture and audit](docs/phase1-architecture.md) · [Device support and measurement](docs/compatibility.md)

## Phase 3 progress

P3.1 adds a shared, bounded on-device camera-frame analysis pipeline for ARCore and the existing Camera2 preview. It currently carries timestamped grayscale frames and available camera/pose metadata; no visual detector or composition guidance is connected yet. Camera2 falls back to its existing stream configuration if the optional YUV output is rejected. See the [Phase 1/2 audit and P3.1 architecture](docs/visual-intelligence-audit.md). Physical-device stream support and performance are unverified.

## Modules

- `:core-model` contains serializable shot, scene, pose and review types and the JVM shot library.
- `:core-continuity` contains the pure Kotlin coordinator, measurements, rules and take scoring.
- `:app` contains the Android Views, ARCore session, asset library, replay sources and presentation models.
- `proxy` is the optional script-text worker. Camera features require neither a token nor an internet connection once the required software is installed.

## Status

No physical phone was connected for this build. Simulator results below use a virtual camera.

| Feature | Status | Verified where | Verified on a phone |
| --- | --- | --- | --- |
| Shot library | Android asset and JVM resource match | JVM tests | No |
| Actor placement and map | Pose math, test actors and projection implemented | JVM logic tests only | No |
| Live shot panel | Evaluates each live pose and limits result refresh to 5 Hz | JVM model tests only | No |
| AR take controls and timer | Pose and gyro data only | JVM tests and emulator CSV playback | No |
| Single subject | One floor mark, no action line | JVM placement, lock and review tests | No |
| Shake | Gyro RMS during live input | Synthetic samples and clock conversion tests | No |
| CSV playback and review | Two 10-second walks at 40 fps, including intentional re-review | JVM tests and emulator crossing | No |
| Portrait layout and recreation | Process-scoped session retains setup, locks and reviews | Device behavior pending | No |
| Physical tracking, vibration and AR preview | Requires ARCore and camera permission | Device behavior pending | No |
| Clean photo and video | Private storage, playback and retake | Emulator JPEG, silent 720p profile, playback and interruption | No |
| Microphone and 1080p | Optional, subject to permissions and device formats | Pending hardware checks | No |

## Build and test

Use the Android SDK and a compatible JDK such as 21. From the repository root run the following commands. In Windows PowerShell use `.\gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :core-continuity:test :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Open FrameLock and allow camera access. Use a rear-camera Android 8.0+ device. AR guide needs a supported device and Google Play Services for AR. The capture screen remains accessible when AR is unavailable.

## Capture and playback

1. Finish any motion take. Tap **Photo / Video**. In **Photo**, tap **Take photo**.
2. For video, select **Video**. Check the size and target rate. If offered, **Lower size** tries the next compatible profile. Audio starts off. Tap **Mic off** to request audio. Denial keeps recording silent.
3. Tap **Record video** and wait for the red Stop control. Stop to finalize and review. **Play** starts playback. **Retake** returns to capture and preserves the original. Use **Review** and **Older / Newer** to browse saved files.
4. The app saves captures in private `files/captures/`. They do not appear in the public gallery. Clearing app data or uninstalling removes them. A recording interrupted by backgrounding is finalized if possible. An incomplete file is never listed as a successful take.

## Replay on the emulator

1. Start an emulator in Android Studio Device Manager and run the **debug** app. Dismiss the permission or installation prompts for a camera-free replay.
2. Open **Setup** if collapsed. Tap **Test actors**, then **Lock from master**. The actors are at (−1, 0) and (1, 0) metres. Both walks start at (0, 1.5).
3. Use **Previous** or **Next** to select a shot and **How to shoot** to expand the steps. Start on the dialogue master for this exercise.
4. Tap **Start take → Good walk → Stop take** before the 10-second walk ends. Start opens the walk chooser and recording begins with the first CSV pose. The line should pass. If playback ends first, the review opens automatically.
5. Tap **Retake**. Repeat with **Crossing walk**, stopping after 6 seconds or letting it finish. The camera crosses near 5.2 seconds and stays across. Check the timestamps and tap **Keep as intentional** to refresh the same review.
6. Tap **Retake** to return without removing the review from memory. Pausing keeps the take open without analyzing it. Live sampling resumes on return. Interrupted replay stops feeding poses and you can tap **Stop take** to review the partial walk. Elapsed time includes interruptions. Explicit **Reset** or process death clears the in-memory session.

For a live phone test, reset and place real actors or a subject, lock, then record for 5 seconds. In a debug build, filter Logcat with `adb logcat -s FrameLock:I`. Compare the per-second pose, tracked pose and gyro counts to the final snapshot. The raw AR frame and gyro event counters are cumulative for the activity. Test actors use CSV poses and intentionally exclude phone gyro data.

The original `table_walk.csv` remains a legacy crossing fixture. The chooser uses `table_walk_good.csv` and `table_walk_cross.csv`. Good means the line stays legal. A moving walk may still fail the static advisory. Old CSVs contain no measured pitch or height.

## Single subject and gyroscope

Choose **Single subject** in Setup. Tap the floor once or choose **Test subject** in debug, then **Lock camera position**. The solo examples are static, handheld, pan, dolly in, dolly out and arc. Static and arc use a 1.5 m example target. The line is not applicable and is excluded from scoring.

When all 3 published checks are inconclusive or inapplicable, the review shows **Not scored** and explains why. Missing evidence alone produces no retake recommendation. Pose and gyro advice carries no points.

The live gyro listener uses SENSOR_DELAY_GAME. The first live frame pairs camera milliseconds with elapsed realtime to estimate an offset. Sensor nanoseconds are divided by 1,000,000 and shifted by that offset. Camera delivery latency remains uncalibrated. CSV walks have no gyro data, so replay and phones without a gyro show **Not verified** for shake.

## Checks and thresholds

The core analyzer retains its published line (50), eyeline (30) and framing (20) weights, including legacy master-shot baseline credit. The motion-only screen reports just the measured line out of 50, with no points for missing video. It excludes advisory checks. Live transitions use pose time relative to the first recorded pose. A sustained crossing appears later in the timeline than its onset because confirmation takes 150 ms.

| Rule | Threshold |
| --- | --- |
| Line | Actor separation ≥0.30 m, master distance >0.25 m. Live warning at 0.35 m with 0.12 m hysteresis. Take review requires ≥80% tracking. A crossing requires >0.02 m across for ≥150 ms and at least 2 samples. |
| Eyeline | For measured faces, at least 3 yaw samples and a ±6° center band. No frame samples in this loop. |
| Framing | Normalized face center x 0.15–0.85 and y 0.12–0.82. Height by shot size is 2–12% extreme wide, 3–18% wide, 7–24% medium wide, 11–32% medium, 14–42% over the shoulder, 18–45% medium close-up and 28–72% close-up. |
| Pitch | Median within 0.17 rad of target, or high ≤−0.17, low ≥0.17, eye-level within ±0.14 rad. Dutch excluded. |
| Distance | Within the larger of 0.30 m and 20% of target. Uses centre depth with ≥50% raw confidence where available, otherwise pose distance if depth is absent. Weak depth is unverified. |
| Cut | At least 30° between bearings for the same subject and shot size. |
| Shake | At least 15 samples over 1 second. RMS limit 0.35 rad/s static, 0.80 handheld, 0.50 for pans, dollies and arcs after subtracting the trailing 1-second mean. Live window 2 seconds. |
| Static | Travel ≤0.10 m and yaw drift ≤0.05 rad. |
| Pan | Turn ≥0.26 rad, peak speed ≤1.05 rad/s and drift ≤0.30 m. |
| Dolly | Directed travel ≥0.50 m and sideways deviation ≤0.25 m, or a planned path corridor of 0.30 m. |
| Arc | Sweep ≥0.52 rad, radius variation ≤15% and angular speed variation ≤25%. |

Path checks require at least 10 tracked samples over at least 1 second. Live line, pitch and distance use the current measurement or the most recent 2 seconds. Unverified results and tracking loss are grey.

## Future OEM integration

The next integration question is whether a device can deliver clean encoded frames, timestamped AR poses and analysis images concurrently. Validate camera stream budgets, synchronization, stabilization crops, thermal limits and sustained frame delivery per device before enabling that path. No proprietary accelerator is assumed.

## Eyeline benchmark

Open **Setup → Eyeline benchmark** outside a take. Enter 0.1–60 samples per second. If the APK has no `face_landmarker.task` asset, select a trusted local MediaPipe Face Landmarker task file (up to 32 MiB). Choose a local video. The picker can temporarily pause AR. Once back, the benchmark runs off the UI and rendering threads. CPU and GPU still share device resources with AR.

Both passes start at 0 ms and request the closest frame at each sampling time. A rate above the clip frame rate can repeat frames. The timer around `detect` includes the first inference. The median averages the middle pair for even counts and p95 uses nearest rank. Total wall time includes model loading, decoding, detection and cleanup. Memory is the highest sampled app-wide proportional set size (PSS), sampled about every 100 ms and at pass boundaries. It includes AR and can miss short spikes and GPU allocations.

Read the summary dialog or filter Logcat by `EyelineBenchmark`. The dialog shows the app-specific path to `eyeline-<timestamp>.csv`. A GPU error restarts the video on CPU. The second row then records CPU timing with `fallback=true`, excluding the failed attempt. The CSV contains only metrics.

## Phase 4 creative experience
Choose a creative goal, explore shots and follow the preparation instructions. Pro settings exposes diagnostics. See [experience and validation](docs/phase4-experience.md).

## Phase 5 camera compatibility and projects

The legacy video selector required an exact H.264 CamcorderProfile and recorder-size match. Empty or incompatible profiles stopped camera initialization before preview creation. The selector now considers recorder-advertised sizes, frame durations, AE ranges and AVC surface encoder capabilities. Recording initialization retries are bounded and can drop audio or analysis. Pro settings provide shareable camera diagnostic logs.

Open **Cinematic projects**, choose a template, capture each shot, select preferred takes, reorder or trim, and choose **Create My Film**. Export uses AndroidX Media3 Transformer 1.5.1 to normalize mixed source formats to a 720 × 1280 canvas with H.264 video and AAC audio; silent portions receive silence. Projects persist locally. Adjacent cuts include planned framing suggestions and measured edge-frame brightness comparisons. Subject identity, actual spatial continuity, and appearance consistency remain unverified without sufficient evidence. Device codec compatibility, audio synchronization and exported playback require Android-device testing.

Device regression checklist: open Quick Camera, take a photo, record silent and microphone video, replay, repeat five takes, switch modes, background/resume, record a guided shot, recreate a frame, and export a project. Phone and emulator playback, device-specific compatibility, thermal behavior and first-time user testing remain pending. No actual hardware performance measurements are available.
