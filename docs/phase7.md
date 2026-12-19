# Phase 7 spatial rig

## Architecture

ARCore remains the measured visual-inertial pose source. The existing GLSurfaceView renders the camera texture followed by floor geometry with ARCore view and projection matrices. Camera2 capture owns its separate session and retains the existing screen-space guides and scene-reference metadata. No world-space measurements are claimed during clean recording.

The legacy CameraPose model remains the continuity input. CameraPoseMapper also exposes a display-oriented camera-to-world Pose6, with metres, a Hamilton quaternion in x/y/z/w order, frame timestamp in nanoseconds, tracking epoch and source. ARCore supplies no per-frame metric uncertainty estimate here. Targets and measured poses are distinguished, and a different epoch cannot be compared.

Camera-local X points right, Y points up, and -Z is the optical axis. World Y is gravity-up. Positive yaw turns toward +X, positive pitch looks up. The relative transform is inverse(target) × current. Its translation is in the target frame and the relative quaternion supplies total rotation angle plus display-oriented yaw, pitch and roll corrections. A dialogue basis projects the actor separation onto the horizontal plane, with the midpoint as origin and X cross Y as Z. Single-subject basis uses the placed mark and locked orientation. Degenerate axes are refused. A shift above 0.15 m or a right-axis dot product below 0.98 invalidates the rehearsal lock. Global drift remains measurable only against external reference evidence.

## Live guidance

- Open Create, choose a movement or supported stationary portrait/product shot and select Spatial Director · Practice. Mark the subject and confirm a starting position. The stored orientation is the station reference rather than an automatic aesthetic prescription.
- The dock draws a phone outline, optical axis, near collar, nested framing rectangles and connecting rails using the active display projection. An additional screen-space collar displays relative position and rotation when within 0.40 m. Amber indicates correction, white indicates geometry, and green precision confirmation requires uncertainty evidence.
- The Ghost Pacer uses the existing sampled straight and analytical orbit paths, with a cumulative distance table. Press the pacer button to move at 0.3 m/s. Its duration is path length divided by speed. Progress ahead/behind and nearest-segment cross-track error produce corrections. Camera turns use existing rotation arcs. A cubic Bézier sampler and smooth pacing profile are available in the deterministic engine; custom control-point editing and adaptive pacing are pending.
- In Pro, the map can switch between overhead and isometric views. Tap to switch, long-press to rotate by 45 degrees, pinch to zoom, and switch again to recenter. It draws the sampled trajectory, observed actor marks and camera directions. It does not reconstruct room geometry.
- Near single-person portrait targets the background worker optionally samples a reduced grayscale frame approximately once per second. The CPU Face Landmarker checks a single face. The inverse image rotation and ARCore image-to-view transform map its center into preview coordinates. Stale, ambiguous, cropped or absent evidence stays unknown. The probe is disabled at moderate heat and closed on pause. Shoulder/body landmarks and metric face depth are pending.
- LightScout retains observed-position recommendations. Frame Memory continues to allow a pose target only within a valid matching epoch, and visual matching remains available in other sessions.

## Calibration, accuracy and sensor fusion

The rig uses the current display projection matrix to construct the frustum rather than a universal focal length. Calibration math independently supports image projection, metric optical-depth unprojection and FOV from applicable intrinsics. The existing Camera2 pipeline handles crop, rotation, mirroring, resolution and camera configuration. No exact AR-to-Camera2 lens matching is asserted.

The alignment experiment uses 0.08 m and one degree as thresholds and requires measurement uncertainty to fit within those limits. Current ARCore poses provide no quantified uncertainty. The UI therefore cannot certify precision readiness. A bounded quaternion gyroscope prediction function accepts only a calibrated camera-local rate aligned within 10 ms of the measured pose and predicts at most 25 ms. It is covered by synthetic tests but is not used for live rendering until sensor-to-camera extrinsics and clock alignment are physically calibrated. ARCore already integrates inertial measurements. No separate accelerometer position integration is performed.

## Catalog and device profiles

The existing 71-entry screen-space catalog remains the fallback. Spatial practice covers stationary hold, handheld, pan, tilt, whip pan, dolly, push/pull, arc, tracking, truck, pedestal and manually locked portrait/product framing techniques. Dialogue uses existing action-line markers; Frame Memory uses a valid saved reference. Other angles/compositions retain visual or orientation guidance. Optical effects and specialty shots retain instructional status. User-selected stationary poses are reproducibility targets, not automatic ideal positions. Depth-capable tracking adds occlusion. Tracking without depth retains plane anchors. A gyro-only device retains orientation and screen-space guidance. A standard camera retains visual examples.

## Validation plan

On a physical phone, mark measured positions at 0.5 m intervals, use a measured tripod height and a calibrated rotation fixture. Collect at least 30 samples per static position and angle, repeat each trajectory five times, and repeat after covering the camera. Record device, Android version, camera ID, ARCore version, lighting, temperature and tracking interruptions. Compare measured position and orientation against the external reference, derive mean, median, RMS, p95 and maximum error. Record jitter and drift over 60 seconds, projected pixel error against a printed known-size target, cross-track error against tape markers and measured orientation prediction residuals. Compare before/after optional prediction only with verified extrinsics. Report CPU and GPU frame times, inference latency, memory, thermal status, capture cadence and dropped samples.

Physical accuracy, latency, and clean media regression are pending for the Phase 7 build. The geometry and timestamp tests are mathematical checks, not proof of centimetre or angular accuracy on a smartphone.

## Local build

`gradlew.bat --offline test :app:assembleDebug` completed successfully with 102 core tests and 126 tests in each app variant (354 executions, zero failures). The installable debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

The fresh Pixel 8 AVD (Android 17/API 37) installed and launched the build. Live AR returned the camera unavailable screen. The Shoot this shot fallback opened Camera2 with the Wide Master guide and displayed the recording timer during silent recording. Review showed an 18.765 s finalized clip with the rehearsal reference and no coaching feedback. The reviewed frame showed no preview guides. Camera ID 10 configured 1280 × 960 at a requested 24 fps, analysis enabled. The preview stream startup log was 1888 ms and the two mode confirmation samples were 550 ms and 297 ms. One recording cadence sample was only 4 fps, thermal status 0 and managed heap 6.3 MB. This is a slow emulator measurement under the current host load, not an encoded frame rate or physical performance claim. Actual world-locked rig rendering, facial alignment and sensor precision remain unverified without a working tracked session.

Local evidence files are in the build directory: phase7-ar.png (AR unavailable), phase7-camera.png (Camera2 fallback), phase7-recording.png (recording controls), phase7-review.png (finalized media review), and phase7-playback.mp4 (emulator screen recording). These are actual emulator screens, with no representation of a tracked 3D rig.
