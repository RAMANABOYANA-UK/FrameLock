# Phase 7.1 implementation checkpoint

## Camera audit

| Entry | Existing behavior | Phase 7.1 checkpoint |
| --- | --- | --- |
| Spatial Director (ArActivity) | ARCore anchors, 6DoF dock, fixed-speed pacer, map and optional face evidence | Optical-center tunnel and dominant-error collar |
| Studio live AR | Actor marks, action line and continuity rehearsal | Selected shot route and world dock from the locked starting pose, with one correction in the finder |
| Studio demo | Sample walk and still image | Existing replay workflow |
| Photo / Video (CaptureActivity) | Camera2 clean media, composition guides and capture settings | Existing separate camera pipeline; spatial tracking pauses during capture |
| Creative shot guide | Shot illustrations and capture entry | Interactive procedural 3D rehearsal for spatial practice shots |

The spatial camera fallback also shows the instructional rehearsal where applicable. Drag horizontally to rotate the demonstration and tap to replay. The scene is an example with invented coordinates, independent of sensor measurements.

## Geometry

The GLES floor renderer draws a sampled, eight-sided corridor at the intended optical center. Its radius is an illustrative 0.25 m; it is neither a measured uncertainty nor an obstacle clearance estimate. Rings are spaced approximately 0.18 m apart (bounded to 24 intervals); completed portions are subdued. Pan and tilt use a stationary optical center and therefore have no walking tunnel. The existing sightline and floor guidance remain visible. The dock connects measured and target centers, and the screen collar chooses lateral, height, distance, yaw, pitch or roll according to the dominant correction. Confirmed lime alignment still requires the existing uncertainty-aware evaluator.

## Device and validation

The Android emulator accepted the debug APK and launched the existing AR entry. ARCore returned FatalException and the application offered its Photo / Video fallback. Switching from dialogue to single subject exposed a pre-existing status reset that hid the fallback; the setup reset now preserves the camera failure state. No physical device was attached. World anchoring, depth occlusion, real-time rendering performance, and clean media under live AR guidance need physical-device testing.

JVM tests cover constant corridor radius, endpoints, no tunnel for rotation in place, and position/rotation correction priority. Existing core and app tests are retained.

## Remaining work

This checkpoint starts the Phase 7.1 priorities. Dynamic uncertainty-dependent tolerance, full Ghost Pacer 2.0, accurate recipe-specific mannequin animation for the entire catalog, richer subject outlines, measured depth/body geometry, spatial LightScout history, unified readiness arbitration and novice usability trials remain open. The existing Camera2 path preserves ordinary capture independently of AR; synchronized world tracking during video recording remains unavailable.
