# FrameLock

## Start here

Swipe the framing examples or tap the arrow to compare a two shot, an over-the-shoulder view and a reverse shot. The examples are references. Open camera starts a clean preview. Use **Shot planner** to prepare a sequence, or **Projects** to edit recordings.

- **Open camera** starts the rear camera without an AR scan. Allow camera access. Choose Photo or Video and use the round shutter. Video starts silent unless you tap Mic off and grant microphone permission. Stop to review, play or share.
- **Face guides** follows up to two visible faces in the camera preview. Ask permission before using it. The phone checks downscaled preview images and discards them. Framing arrows and tips stay out of the recording. This does not establish identity or world coordinates.
- **Gallery** reopens local photos, clips and exported films. Share important work before uninstalling or clearing app data.
- **Projects** lets you choose a template and record shots or insert existing videos. Use Edit shot to choose and trim takes. Select Create My Film and Export MP4. Use Switch or create project to return to a previous timeline.
- **Shot ideas** opens the technique library, guided practice, settings and Frame Memory. For matching an earlier composition, use Frame Memory in Photo mode.
- **9s demo** illustrates a conversation cut using a mirrored still. Tap Watch the fix to compare a safer camera path.
- **AR guide** is optional rehearsal. Sweep sideways over a textured floor and aim the green circle at each person’s feet, at least 30 cm apart. Use the mark buttons, lock your side and track the take. If the floor is shiny, try a rug or use Open camera without AR. Marks are fixed and need resetting when actors move. Scroll down on the home page to open AR history. Reviews contain path measurements, not video.

The integrated Android build uses Gradle 8.10.2, AGP 8.7.2, SDK 35 and Android Studio’s bundled Java 21. Run `gradlew.bat :app:assembleDebug :app:testDebugUnitTest :core-continuity:test :app:lintDebug`. The APK is under `app/build/outputs/apk/debug`.


**The continuity-aware camera** · Every shot remembers the last.

Changing camera position between cuts can reverse the apparent relationship between two people. FrameLock locks a legal side from a master shot, follows the phone relative to placed subjects and shows when a move threatens that relationship. A sensor take records evidence for review. The bundled library has **71 shots** including **16 LIVE**, **43 FRAMING_GUIDE** and **12 REFERENCE** entries.

FrameLock has two separate camera paths. **AR guide** uses spatial tracking for rehearsal, motion feedback and timed continuity review. **Photo / Video** opens the rear camera for clean JPEGs or H.264 MP4s, with optional microphone audio. Switching to capture pauses AR. A saved clip has no synchronized tracking, camera overlays or continuity score.

**RECREATE · Frame Memory** saves a reference image locally, supports ghost comparison and measured alignment. Open Recreate in the AR guide for same-session metric guidance or inside Photo / Video for visual-only recreation and clean full-resolution capture. Tap Lock Frame, move, then follow the correction and compare the ghost. Saved references can be reopened, renamed, marked with a subject region and deleted after confirmation. [Frame Memory architecture, score and demo](docs/frame-memory.md).

[Demo and phone checklist](docs/phone-validation.md) · [Architecture and audit](docs/phase1-architecture.md) · [Device support and measurement](docs/compatibility.md)

[experience and validation](docs/phase4-experience.md).

## Phase 5 camera compatibility and projects

The legacy video selector required an exact H.264 CamcorderProfile and recorder-size match. Empty or incompatible profiles stopped camera initialization before preview creation. The selector now considers recorder-advertised sizes, frame durations, AE ranges and AVC surface encoder capabilities. Recording initialization retries are bounded and can drop audio or analysis. Pro settings provide shareable camera diagnostic logs.

Open **Cinematic projects**, choose a template, capture each shot, select preferred takes, reorder or trim, and choose **Create My Film**. Export uses AndroidX Media3 Transformer 1.5.1 to normalize mixed source formats to a 720 × 1280 canvas with H.264 video and AAC audio; silent portions receive silence. Projects persist locally. Adjacent cuts include planned framing suggestions and measured edge-frame brightness comparisons. Subject identity, actual spatial continuity, and appearance consistency remain unverified without sufficient evidence. Device codec compatibility, audio synchronization and exported playback require Android-device testing.

Device regression checklist: open Quick Camera, take a photo, record silent and microphone video, replay, repeat five takes, switch modes, background/resume, record a guided shot, recreate a frame, and export a project. Phone and emulator playback, device-specific compatibility, thermal behavior and first-time user testing remain pending. No actual hardware performance measurements are available.
