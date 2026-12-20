> Historical reference from 85443b0. Feature descriptions and counts below apply to that revision. See [current verification](phone-validation.md).

# FrameLock frontend migration and verification

## Source and navigation

The original Studio is commit `f9545e3`, the second parent of `d732f46`. The first parent is `c137640`. Compared against that second parent, `6e53fc4` and `435cd61` added discovery, library and settings composables alongside the original nine UI files. Their launcher opened discovery first. The current manifest makes StudioActivity the sole launcher. No rollback of main or replacement of the Camera2 encoder was needed.

Original code retained under `app/src/main/java/com/framelock/app`:

- The historical AR host became StudioActivity at merge. ShotSession, ScenePlanner, FramingTip, MapProjection and LineWarning support the original views. Studio.kt owns animated panel transitions and the back stack. Finder.kt owns the demo/live HUD, shutter, placement, line indicator, grid and dock. Panels.kt contains shot lists, tools, toggles, takes and reset. Planner.kt, ShotCoach.kt, Review.kt and AxisMap.kt implement planning, lessons, review and mapping.
- Style.kt supplies StudioTheme, photographic dissolve, low-resolution frost, glass borders, Glyph paths, type sizes, Label, Body, Dot, Action, RoundAction, time labels and colors. CameraFrost.kt samples live surfaces. The original café master, Riya and Kabir stills, icon, demo CSV and face model remain. No independent font or animation resource is required.
- Workspace.kt composes these primitives into scrollable pages, glass panes, fields, progress meters and dialogs. The new Finder Create action opens CreativeActivity as a tool menu. Back returns to Finder. The existing Android activity stack keeps the Camera2 and ARCore hosts separate. The preexisting rehearsal and advanced practice sessions retain separate scene and take state. Camera2 media does not inherit a rehearsal score.

## Coverage matrix

A = original, B = extended, C = added outside the original Studio. Evidence names refer to PNGs in the accompanying screenshot archive. A screenshot verifies navigation and the visible state only. The captures span several builds during this migration. No physical phone was connected for this audit.

| Feature and screen | Source and UI | Data and functional status | Navigation evidence and gaps |
|---|---|---|---|
| Launch, rehearsal, grid, mode switch | B Finder and StudioTheme | Original CSV and stills, explicit Demo mode | launch, demo-start. No custom splash beyond Android launch |
| Scene planning and coverage | A Planner and ShotList | ScenePlan, actors, shot selection, local script parsing | shots, planner. Did not overwrite saved plan |
| Shot Coach, tools, face checks | A ShotCoach and Tools | Original grid and guidance, optional MediaPipe samples in live AR | coach, tools. Face evidence needs phone |
| Action line, path, crossings | A AxisMap and Review | Original demo replay crossed at 4.8 s and scored 50/100 | map, review, review-end, takes. Rehearsal only |
| Create, onboarding, goals | C CreativeHome and CreativeWelcome | Camera, projects, memory, library, recent shot and preferences | create, intro. Intro appears on first Create visit |
| Discovery, filters and practice | C CreativeLibrary and CreativeGuide | 71 library entries, steps, diagram, exercises and live practice where supported | library-final, detail-final, guided. Diagrams are schematic and some techniques share an illustration |
| Camera and recording | C CaptureActivity HUD and stable TextureView | Camera2, JPEG, silent or mic video, timer, retry, quality, camera selection | camera, video-mode, record, saved, options. Silent recording verified. Front camera, mic, permission denial and format recovery need device tests |
| Advanced practice | C ArActivity, ShotPanelView and ReviewDialog | ARCore GL, single or dialogue marks, locks, line, shake, depth, movement, replay and advisory review | ar, pro-final, practice-review. Debug crossing replay produced 401/401 tracked samples and a crossing at 5.3 s. Emulator returned FatalException from ARCore, so live AR, drift, gyro, instant placement and spatial matching are unverified |
| Visual advice | B Finder and C camera HUD | Face framing in Studio, grayscale lighting and AF hints in Quick Camera. No automatic identity tracking, horizon verification or comprehensive Director analysis engine | Frame advisory unit tests. Phone calibration pending |
| Gallery, playback and sharing | C MediaReviewActivity | Local JPEG and MP4, VideoView playback, user initiated URI grant | gallery and saved. Share target not exercised |
| Settings, diagnostics, privacy and help | C CreativeSettings, Studio tools and benchmark dialogs | Beginner, Creator, Pro, contrast, haptics, offline voice, system storage and permission settings, debug capability report | settings-final, help, settings-pro. Voice availability, vibration, benchmark GPU and OS settings unverified |
| Frame Memory | C RecreatePanel with Compose controls and native ghost and region selection | Saved and reopened local reference, captured JPEG and toggled before/after. Library supports rename and confirmed deletion | memory-entry, reference-library, alignment, matched, comparison. Manual region, deletion, heat and tracking-loss cases untested |
| Scene builder and timeline | C FilmProjectActivity, Workspace, Pane, Meter | FilmTemplates, ProjectStore, Clip editor, Camera2 result. Recorded one take into the first empty slot in the emulator project and opened its editor | project-setup, project-capture, project-record, timeline-edit. Did not replace existing project or test destructive edits |
| Export | C Timeline, configuration, progress and MediaReviewActivity | Media3 RoughCut, cancel flag, failure feedback. A 720 × 1280 silent single-clip export completed and played | export, export-progress, export-result, playing. No mixed-format, 1080p, mic sync, cancellation or low-storage test |

## Build and verification

The debug package is `com.framelock.app`, version 1 (`1.0.0-hackathon`). Its sole launcher resolves to `.StudioActivity`. The merge had kept the original host under that name. There is no separate MainActivity. Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. The debug build includes replay and capability inspection. Release compiles without those controls. No SDK, Gradle or library versions changed.

Run `gradlew.bat --offline test :app:assembleDebug`. JVM reports show 102 core-continuity tests, 90 app debug and the same 90 app release tests. FrameAdvisoryTest covers missing and neutral samples, shadows, highlights and failed focus lock. The desktop verification used emulator-5554. A successful build is not evidence for sensor accuracy or phone-specific recording stability.

## Limits and validation still needed

- Only the original supported features were used for sensor claims. Subject selection is manual in Frame Memory. Studio provides single-face framing when available. There is no general automatic person tracking, calibrated horizon assessment, automatic visual continuity scoring or separate Director model. The diagrams and practice checklist are learning aids.
- The project store holds one active project. Replacing it retains the media. Rehearsal, advanced AR practice and Camera2 capture have separate lifecycles. AR review is for motion data. Media review does not claim AR analysis. Offline voice requires an installed English voice.
- Check installation and camera handoff, first-run permissions, compact and large text layouts, interruptions, ARCore installation, real lighting, thermal load, sustained FPS, depth and gyro noise, tracking drift, face analysis and physical device playback. Verify trim, reordering, replacement, multiple audio formats, cancellation, low storage and error recovery before relying on export.
- The emulator now contains the local test clips, export, reference and matched picture. No existing user data was cleared.

## Changed files

Paths in the implementation commit, grouped by folder. This report is the additional documentation change.

- app\src\debug\java\com\framelock\app — ArCapabilities.kt
- app\src\main — AndroidManifest.xml
- app\src\main\java\com\framelock\app — ArActivity.kt, CreativeActivity.kt, CreativeUi.kt, MiniMapView.kt, ReviewDialog.kt, ShotPanelView.kt
- app\src\main\java\com\framelock\app\capture — CameraPlan.kt, CaptureActivity.kt, CaptureEngine.kt, FilmProjectActivity.kt, MediaReviewActivity.kt, RoughCut.kt
- app\src\main\java\com\framelock\app\memory — RecreatePanel.kt
- app\src\main\java\com\framelock\app\ui — CreativeHome.kt, CreativeLibrary.kt, CreativeSettings.kt, Finder.kt, Studio.kt, Style.kt, Workspace.kt
- app\src\main\java\com\framelock\app\vision — BenchmarkPanel.kt, FrameAdvisory.kt, LatestFrameAnalysisPipeline.kt
- app\src\main\res\xml — captures.xml
- app\src\release\java\com\framelock\app — ArCapabilities.kt
- app\src\test\java\com\framelock\app\vision — FrameAdvisoryTest.kt
