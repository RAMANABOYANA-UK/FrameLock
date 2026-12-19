# FrameLock

[Phase 7 spatial rig, coordinate conventions and validation protocol](docs/phase7.md)

[Phase 6.1 visual guides, camera controls and verification](docs/visual-director.md)

[Phase 6 architecture, demo walkthrough, emulator measurements and phone checklist](docs/phase6.md)

**The continuity-aware camera** · Every shot remembers the last.

Changing camera position between cuts can reverse the apparent relationship between two people. FrameLock locks a legal side from a master shot, follows the phone relative to placed subjects and shows when a move threatens that relationship. A sensor take records evidence for review. The bundled library has **71 shots** including **16 LIVE**, **43 FRAMING_GUIDE** and **12 REFERENCE** entries.

FrameLock has two separate camera paths. **AR guide** uses spatial tracking for rehearsal, motion feedback and timed continuity review. **Photo / Video** opens the rear camera for clean JPEGs or H.264 MP4s, with optional microphone audio. Switching to capture pauses AR. Captures opened from a planned shot retain the rehearsal scene and available lock metadata in a local sidecar. Spatial tracking and a continuity score during the recorded clip remain unavailable.

**RECREATE · Frame Memory** saves a reference image locally, supports ghost comparison and measured alignment. Open Recreate in the AR guide for same-session metric guidance or inside Photo / Video for visual-only recreation and clean full-resolution capture. Tap Lock Frame, move, then follow the correction and compare the ghost. Saved references can be reopened, renamed, marked with a subject region and deleted after confirmation. [Frame Memory architecture, score and demo](docs/frame-memory.md).

[Demo and phone checklist](docs/phone-validation.md) · [Architecture and audit](docs/phase1-architecture.md) · [Device support and measurement](docs/compatibility.md)

[experience and validation](docs/phase4-experience.md).

## Phase 5 camera compatibility and projects

The legacy video selector required an exact H.264 CamcorderProfile and recorder-size match. Empty or incompatible profiles stopped camera initialization before preview creation. The selector now considers recorder-advertised sizes, frame durations, AE ranges and AVC surface encoder capabilities. Recording initialization retries are bounded and can drop audio or analysis. Pro settings provide shareable camera diagnostic logs.

Open **Cinematic projects**, choose a template, capture each shot, select preferred takes, reorder or trim, and choose **Create My Film**. Choose portrait 9:16 or landscape 16:9. Media3 Transformer fits mixed source formats into the chosen canvas with H.264 video and AAC audio. Silent portions receive silence. Adjacent cuts include edge-frame brightness and single-face framing and head-angle comparisons when available. Identity and live spatial continuity remain unverified.

Emulator testing has exercised JPEG capture, short video capture and playback, LightScout, photo review, demo-to-camera handoff and AR unavailable fallback. A physical phone has not been attached for the current prototype validation. The [phone checklist](docs/phone-validation.md) and [compatibility log](docs/compatibility.md) distinguish measured emulator results from pending phone measurements.
