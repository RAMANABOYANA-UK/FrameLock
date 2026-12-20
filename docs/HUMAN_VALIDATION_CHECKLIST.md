# Physical release gate

Device / Android build / APK commit / lens / lighting / tester / date / ambient temperature ______. Repeat on each phone. Every blank result below means **NOT MEASURED / HUMAN VALIDATION REQUIRED**. Log failures with timestamps and preserve original media. Stop release for capture, playback, media loss, navigation, ghost or false verification failures.

|Equipment beyond phone|Steps|Expected result and failure condition|Measure|Result|
|---|---|---|---|---|
|APK and USB|Install, grant camera, open Photo and Video, switch lens then return five times including background and resume|Preview returns each time without black screen or camera busy loop|Time to first moving frame and failures/5|____|
|Test subject and low light|Choose portrait, automatic settings, tap face, adjust shoulders and lighting, capture and review|Ghost visible, detected geometry distinct, no stale ready after covering lens, readable JPEG|Screenshot and dimensions, compare requested versus reported controls|____|
|Mic and clapper|Deny mic then allow. Record five short takes, interrupt one with Home, play completed files|Silent takes labelled, expected sound on mic takes, no corrupt files|Count playable files, durations, frame rate, clap offset|____|
|System Gallery and expendable media|Save twice, restart, share, reject, cancel deletion, try project take and confirm only on disposable original|One public copy, no unintended loss, project media protected|Count items and compare original bytes before explicit deletion|____|
|Textured floor, tape, tripod, protractor|Lock AR dock, move 1 m, rotate 30°, face away, return. Cover camera then restore|Geometry stable, edge arrow returns to dock, no false alignment on loss|Record position and angle errors, drift and reacquisition time|____|
|Depth-capable device, metre stick|Point at surfaces 1 and 2 m away and then reflective surface|Compare supported values, missing confidence cannot prove distance|Log centre depth, confidence and absolute error|____|
|Marked path and stopwatch|Follow movement tunnel and pacer, vary speed, switch to clean capture|Guidance responds to speed, recording never claims simultaneous AR|Compare time and path, inspect review label|____|
|Two actors and floor tape|Place A/B, lock, cross, mark intentional, retake same side|Crossing remains visible independently of creative choice|Compare event timestamps with observer log|____|
|Printed reference|Save Frame Memory and recreate after restart|Reference persists and unavailable anchors cannot verify alignment|Screenshots before and after|____|
|Silent and mic clips|Assemble dialogue project, trim, export both orientations and replay|No missing audio, drift, stalls or unintended crop|Time export and check clap offset at start and end|____|
|Battery monitor and thermometer|Run preview, AR and video 10 min each at fixed brightness|No shutdown or sustained unusable frame loss|Battery %, temperature, thermal state and cadence every minute|____|
|New user and TalkBack|Repeat portrait at large font, reduced animation and cutout display|Can reach controls and save without coaching|Time, blocked controls and prompts needed|____|
|Separate Shared Camera build only|Check concurrent preview, tracking, encoded video, loss, resume and heat|No merge without playable video, continuing valid pose stream and measured synchronization|Compare sensor timestamps to decoded PTS with uncertainty|____|

## Demo recording order

1. Portrait. Open Shot ideas, preview a portrait, use automatic settings, Person Ghost and LightScout, align and take a photo. Review → Save to Gallery or manage → Save to Gallery.
2. Movement. Preview a dolly, place subject and lock the start in AR guide. Follow tunnel and pacer. Explain the handoff, switch to clean video, record and replay. Show rehearsal separately.
3. Dialogue. Mark two actors, show ghost targets and legal side, deliberately cross and review. Show the intentional label and a corrected rehearsal. Record clean clips and assemble them in Projects → Dialogue scene → Create My Film.

Use consenting participants. Capture actual demos on hardware. Never substitute the animated demo for test footage.
