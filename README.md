# FrameLock

FrameLock is an Android camera guidance prototype. The portrait shooting screen records camera poses only. It does not capture video or audio.

## Status

**Nothing has been tested on a physical phone yet.** Local JVM tests exercise the logic behind the screens.

| Feature | Evidence so far | Still to check on a phone |
| --- | --- | --- |
| Shot library and shot navigation | Asset parity and button state tests | Startup, badge, instructions and navigation |
| AR camera and actor setup | Pose math, test actors and map projection tests | Installation, camera preview, floor hits, anchor drift and pitch accuracy |
| Live guidance | Synthetic poses, tracking loss and verdict color tests | Panel timing, vibration and readability while moving |
| Take review | Both CSV paths run through the coordinator, including intentional re-review | Timer, scrolling, buttons and review dialog |
| Recreation | Coordinator and AR session are process-scoped | Recreate the activity and verify anchors and locks still align |
| Video, eyeline and framing | No video in this take loop | No visual verification is available |

## Try a debug take

1. Launch the debug app. Dismiss camera or AR prompts if using replay without a camera.
2. In **Setup**, tap **Test actors** and **Lock from master**. Both walks start at the same tracked pose.
3. Choose a shot with **Previous** or **Next**. Open **How to shoot** for the description and steps.
4. Tap **Start take**, then **Replay**. Choose **Good walk** to stay on the master side or **Crossing walk** to cross halfway through. Each walk lasts 10 seconds.
5. Tap **Stop take** to review. **Keep as intentional** re-evaluates a crossing. **Retake** returns to shooting with the locks intact.

The good walk tests the line. A moving camera can still fail a static-shot advisory. The published score can include baseline credit for wide master shots. The review labels vision checks **Not verified** because it receives zero video frames. Advisory checks carry no points.

For live input, reset the test setup, grant camera permission, tap two tracked floor positions, and lock from the master position. Start requires a locked shot and tracking. Stop remains available if tracking is lost. Locks are held in memory and are cleared by reset, finishing the activity or process death.

## Local checks

With the Android SDK and a compatible JDK configured, run `./gradlew :core-continuity:test :app:testDebugUnitTest :app:assembleDebug`. On Windows use `.\gradlew.bat`. The debug APK is in `app/build/outputs/apk/debug/`.
