# FrameLock — Continuity Co-Pilot for Phone Filmmakers

![core-tests](https://github.com/RAMANABOYANA-UK/FrameLock/actions/workflows/core-tests.yml/badge.svg)

Android multi-module project structured for parallel 3-member hackathon development (**Dec 16–20**).

## Module Architecture

| Module | Owner | Contents |
| :--- | :--- | :--- |
| `:core-model` | Shared Contract | Pure Kotlin models (`CameraPose`, `ActorSetup`, `ShotPlan`, `LineEvaluation`, `TakeReview`, `ScoreWeights`). Zero Android dependencies. |
| `:core-continuity` | **Member 2** | Pure Kotlin `ActionLine` geometry engine, `ActionLineMonitor` (hysteresis + tracking-loss freeze), `ShotLocker`, `ContinuityCoordinator`, `DemoSceneProvider` (3-shot café demo), `ScriptParser` (strict JSON schema + 1 retry + fallback), `TakeAnalyzer` (deterministic line check, eyeline check, framing check), and JUnit tests. |
| `:app` | **M1 + M2 + M3** | Android app wiring: `OkHttpScriptTransport` (script text only), `MediaPipeEyelineAnalyzer` (on-device Face Landmarker), ready for Member 1's Camera2+ARCore engine and Member 3's Jetpack Compose screens. |

## Security & Privacy Rules
- **No model key in repo or APK:** Only script text leaves the phone, through our own HTTPS proxy (`proxy/`). No model key exists in the app, and footage never leaves the device.
- **Proxy setup (local):** Set `FRAMELOCK_SCRIPT_PROXY_URL=https://...` and `FRAMELOCK_APP_TOKEN=...` in `local.properties` (never committed).
- **Proxy server requirements:** Store `GEMINI_API_KEY` and `APP_TOKEN` only as Cloudflare Worker secrets (`wrangler secret put`), accept `POST` only, verify `X-FrameLock-Token`, reject bodies over `24,000` UTF-8 bytes and `userPrompt` over `9,000` UTF-8 bytes, rate-limit per IP (~20 requests/min via Cloudflare WAF), set a quota/budget limit on the key in Google AI Studio, verify in AI Studio before deploying that the pinned Flash model in `proxy/src/index.js` is active (a retired model returns `502` and triggers silent fallback to the café scene), do not log script text, return `{"json": "<model output>"}`, and test from the phone on mobile data (not only Wi-Fi). Note: `APP_TOKEN` only deters casual abuse since it is compiled into the APK—the key quota and WAF rate rule are the real protections.
- **No Gemini Nano claim:** Script parsing uses the cloud proxy with an offline hardcoded 3-shot café fallback.
- **Published Score Weights:** `50` pts (180° Line Check) + `30` pts (Eyeline Check) + `20` pts (Framing Check) = `100` pts. A check that cannot be verified is left out and the score is re-based on the rest. Prop checking is out of scope for MVP (future work).

## Moto Edge 50 Eyeline Sign Calibration (`YAW_SIGN`)
`MediaPipeEyelineAnalyzer` logs per-frame yaw under tag `MediaPipeEyeline` using `YAW_SIGN = 1.0`. Before demoing, record three 5-second clips at ~1.5 m and fill in the observed medians:

| Clip | Target Median | Observed Median (Moto Edge 50) |
| :--- | :--- | :--- |
| Nose pointing to frame-right | `>= +10°` | *pending device run* |
| Nose pointing to frame-left | `<= -10°` | *pending device run* |
| Straight at lens | `-6°` to `+6°` | *pending device run* |

If the right and left medians are inverted, flip `YAW_SIGN = -1.0` in `MediaPipeEyelineAnalyzer.kt`.

## Setup & Running Tests
1. Open this folder in **Android Studio** (JDK 17 + Android SDK 35).
2. Download Google's `face_landmarker.task` model into `app/src/main/assets/face_landmarker.task` for on-device eyeline analysis.
3. Run Member 2's pure-Kotlin JUnit suite:
   ```bash
   ./gradlew :core-continuity:test
   ```

   ![Tests passing](docs/tests-green.png)
