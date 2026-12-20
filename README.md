# FrameLock

## Studio navigation in 1.5

Use the bottom bar on Home and Gallery for **Home**, **Camera**, **AI Coach** or **Gallery**. The coach shortcut opens the style picker once the camera is ready. Choose **Camera** and tap the expand icon on the right for an unobstructed view with a floating shutter. Exit with the close button. The preview preserves the camera aspect ratio.

Gallery filters the grid by media type. Tap a thumbnail for playback or photo review. **Photography review** shows centre brightness, clipped highlights and shadows. In **Projects**, tap a numbered timeline tile to jump to that shot. Orange tiles have a selected clip. Open **Shot ideas → Explore shot library** for illustrated shot cards.

## Live Coach

1. Tap **Open camera → AI Coach**. Pick a style and read the pose cue. Start coaching only with permission from everyone in the frame. **Edit coach** changes style or stops guidance. Look in **Shot ideas** for the pose direction on each shot.
2. Frame one person, or two for Couple. For Street, Social and Action, include feet. The overlay connects visible joints. Move in the direction shown on screen. For Product, position the item yourself. The score uses simple rules for composition, edge clutter, brightness and phone movement. It cannot measure artistic quality or verify expressions.
3. Try the zoom buttons if available. The active camera reports its zoom range on Android 11+. Cropping is possible. Rear camera estimates use reported sensor sizes and focal lengths. A 3× suggestion cannot guarantee a physical telephoto lens.
4. Optional spoken cues use Android text-to-speech. For one hands-free photo, enable the switch in Photo mode and hold the corrected pose with the phone steady for 1.5 seconds. Missing motion readings, missing joints or unsupported devices prevent automatic capture. Changing zoom or opening Edit coach disarms it. Coaching ends when the shutter is pressed.
5. **Golden hour today** uses manually entered latitude and longitude and the phone time zone. Estimates use solar elevation between −4° and 6° and ignore weather and terrain.

Pose processing uses the bundled [MediaPipe Pose Landmarker Lite, float16 v1](https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task). With no compatible native library the coach uses face framing instead. Analysis pauses at moderate thermal stress.

## AR takes

For moving paths, select **Ghost pacer · adaptive**. The ring slows when you fall behind and pauses off the path. On supported portrait shots near the target, a recent face location and confident depth sample enable an approximate face-area distance. This is a surface reading, not a body measurement.

After locking a real AR shot, optionally choose **Include silent AR video** before **Start take**. Stop the take to export the primary camera video into **Gallery**. ARCore writes a temporary private sensor dataset, which the app removes after export. Pausing ends the clip. Recording quality depends on ARCore. If recording is unavailable, path tracking can still continue. Reviews retain path measurements separately.

## Start here

Choose **Open camera** for photos and videos. The four Studio tools are Projects, Shot ideas, Shot planner and AR guide. The demo and AR history appear below the grid.

- **Open camera** starts the rear camera without an AR scan. Allow camera access. Choose Photo or Video and use the round shutter. Video starts silent unless you tap Mic off and grant microphone permission. Stop to review, play or share.
- **Face guides** follows up to two visible faces in the camera preview. Ask permission before using it. The phone checks downscaled preview images and discards them. Framing arrows and tips stay out of the recording. This does not establish identity or world coordinates.
- **Gallery** reopens local photos, clips and exported films. Share important work before uninstalling or clearing app data.
- **Projects** lets you choose a template and record shots or insert existing videos. Use Edit shot to choose and trim takes. Select Create My Film and Export MP4. Use Switch or create project to return to a previous timeline.
- **Shot ideas** opens the technique library, guided practice, settings and Frame Memory. For matching an earlier composition, use Frame Memory in Photo mode.
- **Watch the 9s demo** illustrates a conversation cut using a mirrored still. Tap Watch the fix to compare a safer camera path.
- **AR guide** is optional rehearsal. Sweep sideways over a textured floor and aim the green circle at each person’s feet, at least 30 cm apart. Use the mark buttons, lock your side and track the take. If the floor is shiny, try a rug or use Open camera without AR. Marks are fixed and need resetting when actors move. Scroll down on the home page to open AR history. Reviews contain path measurements, not video.

The integrated Android build uses Gradle 9.7.1, AGP 9.5.3, compile SDK 37.1 and Android Studio’s bundled Java 21. Run `gradlew.bat :app:assembleDebug :app:testDebugUnitTest :core-continuity:test :app:lintDebug`. The APK is under `app/build/outputs/apk/debug`.


**An Android camera assistant for photography, filmmaking and visual continuity.**

FrameLock helps creators plan a shot, rehearse camera movement, compose a frame, capture clean media and review the result. It combines augmented reality, on-device computer vision and cinematography rules in a mobile workflow designed for both beginners and experienced filmmakers.

## Features

| Feature | What it does |
| --- | --- |
| Shot library | Explore 71 photographic and cinematic techniques with descriptions, visual guides and shooting instructions. |
| Spatial Director | Place subjects with ARCore anchors, rehearse a camera position and follow world-space action lines, camera docks and movement tunnels. |
| Interactive shot rehearsal | Rotate and replay an illustrated 3D scene to understand supported camera movements before shooting. |
| Continuity engine | Establish an action axis, warn about potential crossings, evaluate camera motion and review tracked takes with explanations. |
| Camera and video | Capture full-resolution JPEG photographs and H.264 MP4 videos with optional microphone audio, device-aware settings and composition guides. |
| Frame Memory | Save local reference images and use ghost overlays to recreate a composition. |
| LightScout and visual intelligence | Compare observed lighting, inspect exposure and receive supported framing and stability guidance using local sensor and image evidence. |
| Cinematic projects | Organize takes, trim and reorder clips, review advisory cut-boundary comparisons and export a portrait or landscape rough cut with Media3. |
| Replay | Rehearse a dialogue scene using repeatable sample trajectories, including a line-crossing scenario. |

## How it works

1. Select a technique from the shot library or create a planned scene.
2. Explore the illustrated shot guide and, on compatible devices, enter Spatial Director.
3. Mark subject positions, confirm a starting position and follow the visual guidance.
4. Open **Photo / Video** to capture a clean photograph or video.
5. Review the recorded media, compare available evidence, or assemble selected takes into a cinematic project.

### Guidance and evidence

FrameLock distinguishes three guidance levels across its shot library.

| Level | Entries | Meaning |
| --- | ---: | --- |
| Live | 16 | Applicable checks use supported sensor or vision measurements. |
| Framing guide | 43 | Visual composition and instructional overlays guide the creator. |
| Reference | 12 | Technique explanations for shots that require equipment, conditions or measurements outside the app's capabilities. |

A check with insufficient evidence is reported as unverified. The continuity review separates its published score from additional advisory checks. A take without scorable evidence is shown as unscored.

## Architecture

| Module | Responsibility |
| --- | --- |
| `core-model` | Serializable scene, subject, shot, pose and review models, plus the shot library. |
| `core-continuity` | Pure Kotlin continuity rules, live evaluation, take analysis and script planning. |
| `app` | Android interface, camera sessions, AR rendering, sensor sampling, local vision analysis, capture, review and export. |
| `proxy` | Optional script planning endpoint. |

**Technology stack** — Kotlin, Android SDK, Jetpack Compose, Camera2, Google ARCore, OpenGL ES 2.0, MediaPipe Tasks Vision, AndroidX Media3, Kotlin coroutines and serialization, and JUnit.

Spatial coordinates use metres with Y up and X/Z on the ground plane. Camera yaw is zero toward negative Z and increases toward positive X. Pitch increases when looking up. The continuity engine runs independently of Android, which allows deterministic JVM testing and recorded-pose replay.

## Build and run

### Requirements

- Android Studio with JDK 17 or compatible tooling.
- Android SDK 37.1 and an Android device or emulator running Android 9 (API 28) or later.
- A rear camera for capture. A compatible device with Google Play Services for AR is required for live world-space guidance.

Clone the repository:

```bash
git clone https://github.com/RAMANABOYANA-UK/FrameLock.git
cd FrameLock
```

Open the project in Android Studio, allow Gradle to sync, select a device and run the `app` configuration. Alternatively, build from the project root:

```bash
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat :app:assembleDebug`.

The generated APK is available at `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected device with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

A previously published prototype is available on the [GitHub Releases page](https://github.com/RAMANABOYANA-UK/FrameLock/releases). Build from the current source for the latest changes.

## Testing and validation

Run the JVM test suites and build the app:

```bash
./gradlew test :app:assembleDebug
```

| Test suite | Tests | Failures |
| --- | ---: | ---: |
| Core continuity | 102 | 0 |
| Android app (debug JVM) | 129 | 0 |
| Android app (release JVM) | 129 | 0 |
| Total | 360 | 0 |

The latest local build completed successfully. GitHub Actions runs the core and debug app unit tests on changes to main and pull requests. [CI workflow](.github/workflows/core-tests.yml).

Emulator trials have exercised photo and video capture, playback, demo-to-camera handoff, LightScout and illustrated movement rehearsal. ARCore session creation failed in the tested emulator, so live world anchoring and real spatial accuracy require compatible physical hardware. Phone-specific recording stability, audio synchronization, thermal performance and sensor accuracy remain to be validated.

## Privacy

Photos, videos, reference frames and sensor evidence are processed and stored locally. The optional script-planning proxy receives script text only, and local script parsing supports offline operation. Proxy configuration is injected through local build settings or environment variables. No API credentials are required for ordinary camera and guidance features.

## Technical documentation

- [Device compatibility and performance](docs/compatibility.md)
- [Physical-device validation checklist](docs/phone-validation.md)
- [Visual Director and camera guides](docs/visual-director.md)
- [Frame Memory](docs/frame-memory.md)
- [Visual intelligence audit](docs/visual-intelligence-audit.md)
- [Frontend verification](docs/frontend-verification.md)
