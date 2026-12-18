# FrameLock

**The continuity-aware camera** · Every shot remembers the last.

Changing camera position between cuts can reverse the apparent relationship between two people. FrameLock locks a legal side from a master shot, follows the phone relative to placed subjects and shows when a move threatens that relationship. A sensor take records evidence for review. The bundled library has **71 shots** including **16 LIVE**, **43 FRAMING_GUIDE** and **12 REFERENCE** entries.

FrameLock has two separate camera paths. **AR guide** uses spatial tracking for rehearsal, motion feedback and timed continuity review. **Photo / Video** opens the rear camera for clean JPEGs or H.264 MP4s, with optional microphone audio. Switching to capture pauses AR. A saved clip has no synchronized tracking, camera overlays or continuity score.

**RECREATE · Frame Memory** saves a reference image locally, supports ghost comparison and measured alignment. Open Recreate in the AR guide for same-session metric guidance or inside Photo / Video for visual-only recreation and clean full-resolution capture. Tap Lock Frame, move, then follow the correction and compare the ghost. Saved references can be reopened, renamed, marked with a subject region and deleted after confirmation. [Frame Memory architecture, score and demo](docs/frame-memory.md).

[Demo and phone checklist](docs/phone-validation.md) · [Architecture and audit](docs/phase1-architecture.md) · [Device support and measurement](docs/compatibility.md)

[experience and validation](docs/phase4-experience.md).
