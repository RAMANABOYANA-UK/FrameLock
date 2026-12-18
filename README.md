# FrameLock

FrameLock is a portrait Android prototype for planning camera shots, checking camera motion and reviewing takes. The View-based shooting screen reads ARCore poses and gyroscope samples or debug CSV poses. It records no video or audio. The bundled library has **71 shots** including **16 LIVE**, **43 FRAMING_GUIDE** and **12 REFERENCE** entries. Live guidance checks only measurable properties. Guide and reference shots provide instructions.

## Modules

- `:core-model` contains serializable shot, scene, pose and review types and the JVM shot library.
- `:core-continuity` contains the pure Kotlin coordinator, measurements, rules and take scoring.
- `:app` contains the Android Views, ARCore session, asset library, replay sources and presentation models.

## Status

No feature has been verified on a physical phone.

| Feature | Status | Verified where | Verified on a phone |
| --- | --- | --- | --- |
| Shot library | Android asset and JVM resource match | JVM tests | No |
| Actor placement and map | Pose math, test actors and projection implemented | JVM logic tests only | No |
| Live shot panel | Evaluates each live pose and limits result refresh to 5 Hz | JVM model tests only | No |
| Take controls and timer | Pose and gyro data only | JVM state and formatting tests | No |
| Single subject | One floor mark, no action line | JVM placement, lock and review tests | No |
| Shake | Gyro RMS during live input | Synthetic samples and clock conversion tests | No |
| CSV playback and review | Two 10-second walks at 40 fps, including intentional re-review | JVM coordinator tests | No |
| Portrait layout and recreation | Process-scoped session retains setup, locks and reviews | Device behavior pending | No |
| Physical tracking, vibration and AR preview | Requires ARCore and camera permission | Device behavior pending | No |
| Video and audio capture | Outside this take loop | No capture tests | No |

## Build and test

Use the Android SDK and a compatible JDK such as 21. From the repository root run the following commands. In Windows PowerShell use `.\gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :core-continuity:test :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`.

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

When all 3 published checks are inconclusive or inapplicable, the review shows **Not scored** and explains why. Missing evidence alone produces no retake recommendation. Pose and gyro advice carries no points. A measured failure can still score 0/100.

The live gyro listener uses SENSOR_DELAY_GAME. The first live frame pairs camera milliseconds with elapsed realtime to estimate an offset. Sensor nanoseconds are divided by 1,000,000 and shifted by that offset. Camera delivery latency remains uncalibrated. CSV walks have no gyro data, so replay and phones without a gyro show **Not verified** for shake.

## Checks and thresholds

The published score uses line (50), eyeline (30) and framing (20). The scorer excludes inconclusive weights and rescales the remainder. It recommends a retake for a failed or inconclusive line, a failed eyeline or a score below 70. Wide shots and two-person masters can receive baseline credit even without video. This screen shows the points but labels these vision checks **Not verified**. Advisory results never change the score or recommendation.

| Rule | Threshold |
| --- | --- |
| Line | Actor separation ≥0.30 m, master distance >0.25 m. Live warning at 0.35 m with 0.12 m hysteresis. Take review requires ≥80% tracking. A crossing requires >0.02 m across for ≥150 ms and at least 2 samples. |
| Eyeline | For measured faces, at least 3 yaw samples and a ±6° center band. No frame samples in this loop. |
| Framing | Normalized face center x 0.15–0.85 and y 0.12–0.82. Height by shot size is 2–12% extreme wide, 3–18% wide, 7–24% medium wide, 11–32% medium, 14–42% over the shoulder, 18–45% medium close-up and 28–72% close-up. |
| Pitch | Median within 0.17 rad of target, or high ≤−0.17, low ≥0.17, eye-level within ±0.14 rad. Dutch excluded. |
| Distance | Median within the larger of 0.30 m and 20% of target. |
| Cut | At least 30° between bearings for the same subject and shot size. |
| Shake | At least 15 samples over 1 second. RMS limit 0.35 rad/s static, 0.80 handheld, 0.50 for pans, dollies and arcs after subtracting the trailing 1-second mean. Live window 2 seconds. |
| Static | Travel ≤0.10 m and yaw drift ≤0.05 rad. |
| Pan | Turn ≥0.26 rad, peak speed ≤1.05 rad/s and drift ≤0.30 m. |
| Dolly | Directed travel ≥0.50 m and sideways deviation ≤0.25 m, or a planned path corridor of 0.30 m. |
| Arc | Sweep ≥0.52 rad, radius variation ≤15% and angular speed variation ≤25%. |

Path checks require at least 10 tracked samples over at least 1 second. Live line, pitch and distance use the current measurement or the most recent 2 seconds. Unverified results and tracking loss are grey.

## Eyeline benchmark

Open **Setup → Eyeline benchmark** outside a take. Enter 0.1–60 samples per second. If the APK has no `face_landmarker.task` asset, select a trusted local MediaPipe Face Landmarker task file (up to 32 MiB). Choose a local video. The picker can temporarily pause AR. Once back, the benchmark runs off the UI and rendering threads. CPU and GPU still share device resources with AR.

Both passes start at 0 ms and request the closest frame at each sampling time. A rate above the clip frame rate can repeat frames. The timer around `detect` includes the first inference. The median averages the middle pair for even counts and p95 uses nearest rank. Total wall time includes model loading, decoding, detection and cleanup. Memory is the highest sampled app-wide proportional set size (PSS), sampled about every 100 ms and at pass boundaries. It includes AR and can miss short spikes and GPU allocations.

Read the summary dialog or filter Logcat by `EyelineBenchmark`. The dialog shows the app-specific path to `eyeline-<timestamp>.csv`. A GPU error restarts the video on CPU. The second row then records CPU timing with `fallback=true`, excluding the failed attempt. The CSV contains only metrics.
