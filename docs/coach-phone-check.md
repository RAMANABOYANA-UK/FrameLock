# FrameLock 1.4 phone checks

Run on a physical phone before declaring the build ready for release. Record the model, Android version and whether the phone supports ARCore Depth. Ask before photographing anyone. Use an open area with a clear walking path for movement tests.

| Check | Expected result |
| --- | --- |
| Open camera → Coach → Professional | The model name matches the phone. Shoulders and arms follow the person in the preview. The overlay stays out of the saved image. |
| Move left and right of centre | The cue points back toward the centre. Tilting a shoulder gives a levelling cue when the face and shoulders fit. |
| Street or Action | Cropping ankles blocks ready status. Action also asks for a wider stance when feet are too close. |
| Couple | One visible person cannot satisfy the two-person rule. Switch sides and check that left and right are screen-relative. |
| Lens | Check 1× and 3× when offered in bright light. Confirm the highlighted ratio, field of view and saved photo agree. Repeat in dim light. A crop is possible. |
| Voice | Listen for changed instructions. Turn off coaching and confirm speech stops. |
| Hands-free photo | With consent, arm one photo. Move the phone to prevent firing. Hold the accepted pose and camera steady. Expect one photo and review. Changing zoom or opening Edit coach should disarm. |
| Product | Check edge clutter and light cues. The manual shutter stays available. |
| Golden hour | Enter local coordinates and compare the two estimated windows with local sunrise and sunset. Check an invalid latitude. |
| AR guide | Establish marks, lock the side, enable silent AR video, start and stop a take. Confirm path review, Gallery playback and normal image orientation. Check that pausing ends the video. |
| Spatial Director | Pick a moving shot. Enable Ghost pacer. Fall behind and then leave the path safely. The target should slow and then pause. |
| Portrait depth | On a Depth-capable device, approach the target with one visible face. Compare the face-area estimate against a measured reference. Cover the face and verify the estimate disappears. |
| Thermal recovery | During normal extended use, check whether coaching pauses at moderate thermal status and resumes after cooling. Do not force overheating. |

If only face framing appears, record the device ABI and look for the pose model message. Face-only mode cannot verify a body pose or trigger a coached photo.
