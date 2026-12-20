# Candidate results · 20 December 2026

**Hardware sign-off pending.** Branch release/flagship-candidate. Tested source c605baf. No production merge or remote publication. See [audit](FLAGSHIP_GAP_AUDIT.md), [hardware tests and demo scripts](HUMAN_VALIDATION_CHECKLIST.md), [configurations](CAMERA_COMBINATION_MATRIX.md) and [OEM options](OEM_INTEGRATION.md).

## Milestones

Approximate elapsed local work time from the session clock. Each row includes inspection, changes, evidence, preserved behavior and the outstanding gate. Counts include debug and release executions of the same app tests. Builds used incremental outputs unless explicitly rerun.

|Step / commit / elapsed|Finding, inspection and change|Regression evidence and build|Next gate|
|---|---|---|---|
|0 fb7febe · 3 min|Inspected manifest, Gradle, README, architecture and sources listed in FLAGSHIP_GAP_AUDIT.md. Recorded gaps there. Branched from clean main 68d4464 to exclude neural weights.|No new test. 452 JVM successful including cached results, debug APK built.|Exercise baseline capture on phones.|
|1 6d46147 · 1 min|CaptureEngine and CapturePolicy could schedule a timeout for rejected video. Guard before scheduling. Normal UI already disables unsupported video. Queue and bounded retries unchanged.|CandidatePolicyTest checks unavailable, closed and ready states. 454 JVM, APK built.|Switch modes after unsupported request, wait 10 s and check preview.|
|2 415a5d9 · 1.5 min|Inspected GhostTemplate, CameraGeometry, PersonGhostController, PreviewRenderer, DockCollarView and ArActivity. Extended PersonGhostView's empty ovals and FloorRenderer with VisualReadiness edge math. Existing tracking gate and near collar retained.|CandidateGuidanceTest checks mirrored roles, single slots, invalid projections and edge directions. 458 JVM, APK built.|Check shoulder scale and behind-camera direction visually. Group remains a pair template. Rear marks are instructional.|
|3 87aff1a · 1 min|CameraPlan profile rate could bypass AE filtering. CapturePolicy chooses a containing range. CaptureEngine logs configured streams and reported AE. Intelligence and ordinary auto modes retained. Added combination matrix.|CandidatePolicyTest covers fixed, flexible, missing and excluded rates. 460 JVM, APK built.|Inspect actual encoded cadence and retry notices per lens.|
|4 fd193f9 · 3.5 min|Inspected LocalMedia, TakeArchive, FilmProject, CaptureActivity, CaptureSceneContext and MediaReviewActivity. Added ClipRecord and GalleryExport. Atomic context and decision writes, recovery, explicit pending publication, confirmed local deletion with project guard. Share and original storage preserved.|ClipRecordTest covers orphan, interrupted writes and project references. 464 JVM, APK built. Offline UTP failed before launch. ADB passed 5 including GallerySmokeTest with damaged receipt.|Android 10+ Gallery. Older devices use Share. Test video, provider-specific rename, interruption and low storage. Duplicate detection relies on stable public name and path.|
|5 9f3ea52 · 1.5 min **separate branch**|Inspected ArSession, CameraPoseMapper and official [guide](https://developers.google.com/ar/develop/java/camera-sharing) and [sample](https://github.com/google-ar/arcore-android-sdk/tree/master/samples/shared_camera_java). Added SharedCameraProbe and SHARED_CAMERA_PROBE.md on experiments/shared-camera-capture. No production camera edits.|Gradle test and both APK assemblies successful, existing 464 JVM results reused. Probe compiled only.|Human opt-in only. No viewfinder, synchronization proof or physical result. Do not merge.|
|6 c605baf · 1.5 min|Inspected Studio controls, ShotCoach, Style, Workspace and tracking recovery. MediaReviewActivity scrolls actions separately from preview. Photography gives one dark-centre suggestion without inferring face exposure. Added HUMAN_VALIDATION_CHECKLIST.md. Existing glass and lime retained.|LightingAdviceTest covers backlight, silhouette and priority. 466 JVM, both APKs built.|Test large fonts, TalkBack, touch targets and all three demos.|
|7 fd4719c report, c605baf tested · 1 min|Rechecked test reports, AndroidTest runner and signing. Updated README and this report only after validation.|466 JVM executions, 5 instrumentation tests, 0 failures. APK signature verified.|Complete physical checklist before distribution.|
|8 documentation · about 1 min|Compared seven manufacturer sources in COMPETITIVE_ANALYSIS.md. Added OEM_INTEGRATION.md. No feature or build changes.|No new tests. Same tested application revision.|Validate differentiation with users and obtain per-device measurements.|

## Reproduction and output

Windows, JBR 21, cached Gradle 8.14.9 because the repository wrapper's offline plugin resolution was unavailable. No Gradle files changed. Core-model has no separate test executions in the XML results.

```text
gradle.bat --offline test :core-continuity:test --rerun :app:testDebugUnitTest --rerun :app:testReleaseUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
BUILD SUCCESSFUL in 11s
103 actionable tasks: 3 executed, 100 up-to-date
```

JUnit XML totals 102 continuity + 182 app debug + 182 app release. No failures or skips. The offline connectedDebugAndroidTest task lacked android-test-plugin-host-additional-test-output 31.7.2. Installed both packaged debug APKs with adb install -r on Pixel_8 API 37 x86_64 and ran the runner directly.

```text
adb -s emulator-5554 shell am instrument -w com.framelock.app.test/androidx.test.runner.AndroidJUnitRunner
com.framelock.app.DeviceSmokeTest:....
com.framelock.app.GallerySmokeTest:.
Time: 0.806
OK (5 tests)
```

The native fallback smoke path is not physical landmark inference. The AR availability check does not open a tracking session. The Gallery smoke test uses a generated JPEG.

APK app/build/outputs/apk/debug/app-debug.apk · 85,185,093 bytes · apksigner v2 verified · SHA-256
`275AE447505D3BD855861A0BF8BA5BB04F87B54223CC96B8AEBC96E3343F39EE`

Private capture evidence includes stable filename-derived IDs, file measurements when readable and optional rehearsal context. No synchronized recording pose samples are available. Decisions never change original scoring. Missing context remains unclassified. Neither an emulator nor a valid signature establishes physical capture reliability.
