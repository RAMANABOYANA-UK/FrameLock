# Phase 6 | Spatial Director and adaptive photography

## Where the 3D guidance went

The Compose finder in StudioActivity supplied frames to actor placement and pose tracking but omitted PreviewRenderer's floorScene callback. Its default yielded no geometry. The GLES renderer already used ARCore projection and view matrices. ArActivity could draw floor marks but supplied no shot trajectory. Quick Camera uses Camera2 and never owns the ARCore world. Demo uses an illustration. These separate entry points explain why a camera preview alone did not imply 3D guidance.

Studio now supplies tracked anchors and the selected dialogue lock. Spatial Director in ArActivity supplies routes as well. AndroidView hosts the preview, and the renderer draws after the external camera texture. The GL thread multiplies projection by view, with clipping planes at 0.1 and 30 metres. No second rendering framework or concurrent AR and recording camera session is required.

## Architecture and boundaries

| Workflow | Evidence and behavior |
| --- | --- |
| Scene Builder, shot library, Shot Coach and Motion Director | Existing plans, illustrations, steps and rehearsal feedback remain accessible. Supported movement lessons open spatial practice. |
| Continuity and Frame Memory | Existing score and review rules are unchanged. Dialogue uses fresh actor anchors. A saved ghost requires the current tracking session and a tracked reference. Other sessions retain visual matching. |
| Spatial Director | Metres, Y up, yaw zero toward negative Z, positive toward X. A lock defines the start. Routes show progress, floor rails, aim and a wireframe phone. A forward offset rail makes backward, lateral and vertical moves visible. Arcs need a marked subject at least 0.5 m away. Pan and tilt target 45 degrees, pedestal 0.45 m. Alignment uses 0.12 rad angular tolerances and 0.16 m position tolerance with separate path corrections. Tracking loss invalidates the rehearsal lock. Reconfirm after recovery. |
| Depth | Optional automatic depth supplies centre distance. An 80 by 60 raw mask uses matching confidence of at least 180/255, samples 0.2–10 m and freshness within 150 ms. Foreground must be at least 18 cm closer to hide geometry. Missing evidence leaves markers visible. Depth cannot establish walking safety. |
| Device compatibility and capture | Camera2 enumerates accessible IDs and advertised controls. Pro shows diagnostics. Actual session configuration tests the stream combination. CameraPlan retains recorder and encoder fallbacks. Lens suggestions use sensor width and focal length or close focus. Select the lens manually before recording. |
| Smart settings | Nineteen profiles prioritize lens, autofocus, motion, exposure bias and cadence. Continuous AF, exposure compensation and video stabilization depend on support. Matching capture results confirm requested modes. Cinema prefers 24, 25 then 30 fps where feasible. Shutter angle is a creative suggestion. High-speed, long exposure, RAW and HDR capture remain unavailable as dedicated modes. |
| Visual intelligence | Latest-frame luma analysis compares the central region with its surround. Gradients estimate texture, which can also reflect noise. Motion, exposure and background advice are provisional. Optional Camera2 analysis slows at moderate heat and stops at critical heat. Capture remains independent. |
| LightScout | Center the same subject for 2–16 observations. Nine intents rank brightness, separation, side contrast and clipping. Camera, tracking epoch and white balance mode must match. When exposure time times ISO is available, reject ratios outside 0.5–2 and scale brightness approximately by the square root of reference exposure divided by current exposure. Otherwise compare processed appearance only. White balance gains and tone mapping can change. No lux, sun direction or color temperature is inferred. |
| Composition and Pose Director | Ten selectable overlays. Tap a point to measure it against center, thirds or golden divisions. Architecture adds an inertial level. Pose is a manual visual example. Moving subjects, anatomy, building lines, identity and artistic quality are unverified. |
| Smart Capture and review | Explicitly arm one photo. Require recent gyro and focused frames, low motion, detail and acceptable clipping for 900 ms. Gaps over 450 ms reset the hold. Manual shutter remains available. JPEG review separates measurements from advice. Optional comparison ranks up to five local photos by clipping in five percentage point bands then center detail. No deletion or overall score. |
| Playback, timeline and export | Existing local review, Media3 rough cuts and audio paths are retained. Phase 6 does not burn guides into files. Mixed-format export, sync and sustained load require phone testing. |

## Competition demonstration and phone validation

1. **A — Dolly.** Open Create, choose a dolly lesson and Spatial Director · Practice. Move slowly over textured ground, tap the subject's feet and confirm the starting position. Check path stability as you move and deliberately drift sideways. Check the area before moving.
2. **B — Orbit.** Choose Arc. Confirm no metric route appears before a reliable mark. Walk partway around a stationary subject and vary radius to trigger correction.
3. **C — Ghost.** Follow the phone outline and aim. Cover the lens to interrupt tracking. Check that the guide disappears and requires a fresh lock. Try a Frame Memory reference in another session.
4. **D — Settings.** Open Photo / Video or Quick Camera, then settings. Compare Architecture, Portrait and Cinematic. Check the reported camera response, framing guides and manual shutter. Log the selected camera, OS, AF, manual controls and actual stream in Pro.
5. **E — LightScout.** Sample two distinct views of one centered subject. Change intent. In tracked AR, return to the suggested observed view and resample. In Camera2, compare visually.
6. **F — Limited device.** Repeat without depth and on a device without AR. Check the example, camera access, missing measurements and unsupported controls.
7. **G — Capture.** Arm one photo, then compare recent photos. Record five clips alternating audio, background and resume between takes, inspect playback and export. Confirm guidance loss is disclosed. Measure cadence, drift, heat and startup.
8. **H — UI.** Check compact screens, large text, glass contrast, scroll access and lens changes. Confirm overlays line up with the preview.

## Validation matrix

| Device | Camera and spatial evidence | Status |
| --- | --- | --- |
| Pixel 8 AVD, Android 17 API 37 | Camera2 ID 10, 1280 × 960 video requested at 30 fps with analysis. ARCore failed creating its session while querying missing camera ID 0. Depth and manual control unverified. | Camera settings confirmation, two LightScout samples, JPEG capture and review, local video review and Live AR fallback exercised. |
| Moto Edge 50 | OS, accessible lenses, manual controls, AR, depth and stream combinations unknown | Physical A–H pending |
| Galaxy S23 | Same fields pending runtime discovery | Physical A–H pending |
| Nord 2T | Prior tracking report only | Phase 6 A–H pending |

Observed during development on the emulator using FrameLockCamera diagnostics. Example preview startup was 373 ms, video preview 296 ms and the recording stream log appeared 4871 ms after engine opening, including time in preview. Requested mode confirmations took 101–160 ms. Preview samples were 22–25 fps. One recording window measured 15 fps from capture timestamps. This is camera cadence, not encoded file frame rate. Review showed 1.987 s and 7.55 s clips. Sampled appearance processing took 4.6–35.3 ms. Observed managed heap was about 7–12 MB and thermal status 0. These samples do not establish sustained performance. AR update time and tracking availability could not be measured on this AVD. The renderer logs these every 120 frames on a working session.

Run `./gradlew test :core-continuity:test :app:testDebugUnitTest :app:assembleDebug`. Local results were 102 core and 106 app tests per build variant, all passing. Debug and release exercise the same app suite. Install `app/build/outputs/apk/debug/app-debug.apk`. Physical validation remains open.
