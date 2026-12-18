# Phase 4 experience and validation

The previous interface opened directly to AR, exposing raw poses, maps and diagnostic controls before the user understood the purpose. Phase 3 supplies camera frame plumbing but no live face detector. The camera architecture has separate AR rehearsal and clean recording sessions.

The redesign adds a skippable introduction, home choices, categorized library, preparation and positioning instructions, eight local camera diagrams, and a clean camera route. Pro exposes raw AR data. Beginner and Creator use concise guidance. Static clean capture uses gyro guidance; AR practice uses the existing measured path rule for completion. Tilt and close-up remain instructional. The practice and clean recording paths are separate.

Test without giving instructions: ask a new user to take a photo, find a pan and dolly, save a reference, and explain how to record or practice. Record time, errors, help requests, confidence and completion. Also test permission denial, playback and camera handoff. No physical usability or new hardware performance results have been collected.

OEM integration would require synchronized encoded video, pose and camera analysis metadata, plus verified stream compatibility and thermal behavior.
