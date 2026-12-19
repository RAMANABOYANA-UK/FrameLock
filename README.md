
# FrameLock

FrameLock helps a two-person film crew keep screen direction consistent across cuts. Set the line between two actors, lock the master camera side, then watch the map while moving.

## Run the demo

Open **FrameLock** in Android Studio, select the **app** configuration and run on Android 8.0 or later. The project uses SDK 35. For a Windows terminal with Android Studio installed in its default location, run the following from the project root.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :core-continuity:test :app:lintDebug
```

The debug APK is in `app/build/outputs/apk/debug/`.

1. Tap **Watch the 9-second demo**. On a two-person shot the still flips to illustrate a change in screen direction. The 9.3-second path approaches the line at 4.2 seconds and crosses it at 4.8 seconds.
2. Drag the review timeline to inspect the camera position. Tap a score row to see its reasoning.
3. Choose **Watch the fix** to turn back before crossing. Compare the two takes under **Reviews**. Alternatively, use **Keep as intentional** on the latest take of a shot if the switch was deliberate.
4. Open **Explore demo shots → Shots → New scene** to enter a title and two actor names. You can also paste a short script with two speaker names on separate uppercase lines or in the form `Ava: Hello`. Offline planning starts with three shots. Remove shots, cycle their focus or add references from the library. Saving replaces the current plan and clears both sessions.

## Use Live AR

On an ARCore-compatible phone, select **Use my camera** and allow camera access. Move slowly to find the floor. Tap the floor at each actor’s feet, at least 30 cm apart. Stand more than 25 cm away from their line. Tap **Lock this side for all shots**, then **Start tracking**. Use the map to remain on the unshaded side. Tap **Stop and review** to review. Camera tools can lock an individual shot, show a grid, or allow a deliberate crossing.

The phone stores the current shot list locally. Reviews and camera paths last for the session. FrameLock does not save video or audio. The demo uses [reference stills](docs/ARTWORK.md) and a CSV path. The wide master gets baseline eyeline and framing points. The score uses verified checks only, so a perfect score alone does not verify every aspect of the shot.

**Check faces locally** is off by default. With the actors’ permission, enable it for a single-subject shot. The phone samples the preview during the take, shows live framing tips, discards each image and uses the last eight observations for head direction and framing review. Open Shot coach for placement and style advice. Frames with multiple faces are ambiguous. Check the left/right calibration on the target device before relying on it. The bundled [Google MediaPipe Face Landmarker](https://developers.google.com/edge/mediapipe/solutions/vision/face_landmarker) uses the [float16 version 1 model bundle](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task).

Cloud script planning is optional. To enable it with a configured worker, set the two values shown in `local.properties.example` locally. Only the cloud planning button sends script text. Keep the Gemini credential on the worker. Offline planning needs no API key.
