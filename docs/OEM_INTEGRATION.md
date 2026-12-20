# OEM integration options

FrameLock has no claimed OEM partnership. Treat capture, guidance and evidence as distinct integration points.

- Public Android path. Keep CameraPlan and CaptureEngine for Camera2 requests, CaptureResult observations, private files, MediaStore publication and Media3 export. Feed timestamped, rotated preview samples through the bounded analysis pipeline. Keep face and pose data local.
- Device dependent. Map per-ID camera metadata, ARCore availability, depth and encoder limits into the [combination matrix](CAMERA_COMBINATION_MATRIX.md). Test each actual session and retain ordinary auto mode. Public extension availability alone cannot establish a multi-stream configuration.
- Experimental. Shared recording needs a validated capture clock and continuous pose evidence. Neural re-posing needs identity and latency checks. Neither belongs in the candidate.
- Privileged integration. An OEM could provide a camera-host adapter for vendor scene modes, calibrated multi-lens transforms or internal processing telemetry unavailable through public APIs. Require explicit access agreements, consent and supported interfaces. No private key probing.
- Potential ISP benefits. A synchronized low-resolution luminance stream and exposure statistics could reduce copies and distinguish clipping from preview tone mapping. Measure accuracy, latency, heat and power before making performance claims. Do not assume access to proprietary processing or acceleration.

Reuse the existing shot recipes, Person Ghost slot geometry, readiness arbiter and continuity rules. Keep capture timestamps separate from displayed and encoded timestamps. Validate lens transitions, stabilization crop, clock offsets, color pipeline, privacy and thermal fallback per SKU and firmware. An absent observation stays unverified.
