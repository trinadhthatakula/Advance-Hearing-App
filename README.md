<p align="center">
  <img src="docs/banner.webp" alt="Advance Hearing with audio controls on the left, the Stream screen in the center, and the microphone picker on the right" width="100%" />
</p>

<h1 align="center">Advance Hearing</h1>

<p align="center">
  <b>An Android app that turns a phone and a pair of wired earphones into a hearing assistant.</b><br/>
  The phone microphone picks up the room; the app removes noise, lifts quiet speech, turns your own voice down,
  and plays the result into your ears. Optional live captions run on the phone with Whisper.
</p>

<p align="center">
  <img alt="Android 9+" src="https://img.shields.io/badge/Android-9%2B_(API_28)-3ddc84?style=for-the-badge&logo=android&logoColor=white">
  <img alt="32-bit and 64-bit ARM and x86" src="https://img.shields.io/badge/ABI-ARM%20%7C%20ARM64%20%7C%20x86%20%7C%20x86__64-555?style=for-the-badge">
  <img alt="Kotlin and C++" src="https://img.shields.io/badge/Kotlin_%2B_C%2B%2B-Compose_%2B_Oboe-7f52ff?style=for-the-badge&logo=kotlin&logoColor=white">
  <img alt="BSD 3-Clause licence" src="https://img.shields.io/badge/License-BSD_3--Clause-4caf50?style=for-the-badge">
</p>

---

## Who it is for

People who find speech hard to follow — a conversation across a table, the TV, a talk in a noisy room — and who
have a phone and earphones but no hearing aid. Nothing leaves the phone except a one-time download of a caption
model, if you turn captions on.

## Where it comes from

Advance Hearing is built on **HARK** by Thivyan Studios —
[github.com/thivyan-studios/hark-app](https://github.com/thivyan-studios/hark-app), BSD 3-Clause. We took that
app and reworked it. HARK's Kotlin package, `com.thivyanstudios.hark`, is kept as it is (the C++ function names
depend on it); the app installs as `com.thivyanstudios.advancehearing`, so the two can sit side by side on one
phone.

Kept from HARK, per [`docs/ROADMAP.md`](docs/ROADMAP.md): the Oboe audio engine, Compose UI, Hilt, Room,
DataStore and whisper.cpp captions. Changed or added here:

| Version | Change (from the commit history) |
|---|---|
| 1.0.0 | HARK rebranded as Advance Hearing |
| 1.1.0 | RNNoise noise removal, mic focus, device volume, UI overhaul |
| 1.2.0 – 1.2.2 | phone-mic-only option and connected-device list; hearing-aid style processing chain |
| 1.3.0 | separate microphone and output device routing, to stop howling |
| 1.4.0 | audit fixes measured on a phone: delay-matched noise removal on its own thread, new compression, own-voice reduction, output safety, offline test harness |
| 1.5.0 | Shared microphone and output pickers, grouped audio controls, improved recording export and caption history, and x86_64 support |
| 1.5.1 | Per-architecture APKs, 32-bit ARM and x86 support, and security fixes for native audio, captions and build dependencies |

## Get it

Advance Hearing requires Android 9 or newer. Starting with v1.5.1, choose the APK that matches your device from the [fork’s releases](https://github.com/trinadhthatakula/Advance-Hearing-App/releases). Most recent Android phones use `arm64-v8a`. To check a connected device, run `adb shell getprop ro.product.cpu.abi` and choose the APK with that value in its filename.

| Device architecture | APK suffix |
|---|---|
| 64-bit ARM | `-arm64-v8a.apk` |
| 32-bit ARM | `-armeabi-v7a.apk` |
| 64-bit Intel or AMD | `-x86_64.apk` |
| 32-bit Intel or AMD | `-x86.apk` |

**v1.5.0** includes both `arm64-v8a` and `x86_64` in one APK. [Download the signed APK](https://github.com/trinadhthatakula/Advance-Hearing-App/releases/download/v1.5.0/AdvanceHearing-v1.5.0.apk) · [Release notes](https://github.com/trinadhthatakula/Advance-Hearing-App/releases/tag/v1.5.0)

**Moving from an upstream build?** This fork uses the same Android package name and a different signing key. Android requires a fresh install when switching from an upstream APK. Export any recordings and save any captions you want to keep before uninstalling the old app. Uninstalling removes the app’s private data.

Open the downloaded APK on your device. If Android prompts you, allow installation from the browser or file manager that opened the file. The app works without an account.

| Earlier upstream releases | APK |
|---|---|
| [v1.4.0](https://github.com/ashokvarmamatta/Advance-Hearing-App/releases/tag/v1.4.0) | `AdvanceHearing-v1.4.0-debug.apk` |
| [v1.3.0](https://github.com/ashokvarmamatta/Advance-Hearing-App/releases/tag/v1.3.0) | `AdvanceHearing-v1.3.0.apk` |

## Use it

1. Plug in **wired earphones** (3.5 mm or USB-C). Bluetooth works but adds a delay you will hear on your own voice.
2. Open the app and allow the microphone.
3. Tap the microphone button. If no earphones are connected, the app still listens but plays nothing (see
   *Safety* below).
4. Under **Audio controls**, expand **Playback**, **Microphone tuning**, or **Voice processing** to adjust the sliders.

| Control | Range | What it does |
|---|---|---|
| Device volume | 0–100 % | the phone's media volume |
| Boost | 0 to +24 dB (default +12) | gain after all processing |
| Microphone | −20 to +50 dB | gain before any processing |
| Ear balance | left … right | sends more sound to one ear (stereo earphones only) |
| Noise suppression | 0–100 % | neural noise removal, up to 24 dB of noise reduction |
| Dynamic compression | 0–100 % | lifts soft speech by up to 20 dB, turns loud sound down |
| My own voice reduction | 0–100 % | turns down sound much louder than a normal talker, by up to 24 dB |
| Extra loudness | 0–100 % | up to +6 dB more gain |
| Mic focus | near … far | favours close or distant sound (±9 dB) |

Choose **Microphone** or **Sound output** under **Sound routing** on Stream or **Audio devices** in Settings. Keeping them on different devices (phone mic,
earphone output) is what prevents howling.

## Screenshots

The current source build is shown on an Android 17 emulator (API 37.2). Select a screenshot to view it at full size.

<table>
  <tr>
    <td align="center"><a href="docs/screenshots/home.webp"><img src="docs/screenshots/home.webp" width="280" alt="Stream is ready with the microphone button, sound routing, and floating navigation bar." /></a><br/><sub><b>Stream</b></sub></td>
    <td align="center"><a href="docs/screenshots/audio-controls.webp"><img src="docs/screenshots/audio-controls.webp" width="280" alt="Playback and Voice processing are expanded to show volume, gain, balance, and noise controls." /></a><br/><sub><b>Audio controls</b></sub></td>
    <td align="center"><a href="docs/screenshots/settings.webp"><img src="docs/screenshots/settings.webp" width="280" alt="Settings groups audio devices, experience, connectivity, and captions." /></a><br/><sub><b>Settings</b></sub></td>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/settings-devices.webp"><img src="docs/screenshots/settings-devices.webp" width="280" alt="The microphone sheet shows Automatic, Bottom microphone, and descriptions of the three system inputs." /></a><br/><sub><b>Microphone picker</b></sub></td>
    <td align="center"><a href="docs/screenshots/sound-output.webp"><img src="docs/screenshots/sound-output.webp" width="280" alt="The output sheet lists automatic routing and explains why live listening mutes the built-in speaker." /></a><br/><sub><b>Sound output picker</b></sub></td>
    <td align="center"><a href="docs/screenshots/settings-whisper.webp"><img src="docs/screenshots/settings-whisper.webp" width="280" alt="The model screen lists Base, Tiny, Base English, and Turbo with descriptions and download buttons." /></a><br/><sub><b>Transcription models</b></sub></td>
  </tr>
</table>

## Permissions and privacy

| Permission | Why |
|---|---|
| `RECORD_AUDIO` | the microphone is the input |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` | keeps listening with the screen off |
| `POST_NOTIFICATIONS` | optional notification drawer visibility while listening |
| `WAKE_LOCK` | keeps the CPU awake while streaming |
| `MODIFY_AUDIO_SETTINGS` | the device-volume slider and audio routing |
| `INTERNET` | downloading a Whisper caption model; nothing else |

Audio is processed on the phone and is not uploaded. The only network code is the model download in
`WhisperModelManager.kt`, which fetches from `huggingface.co/ggerganov/whisper.cpp`. Recordings made with the
Record button stay in private storage until you export them. Export lets you choose a previous take after restarting the app. Android backup and device transfer include only DataStore settings. Captions are saved to History when listening stops. Save to History and Discard are also available during capture.

## What the app does to the sound

```
phone mic ─► input gain ─► noise removal (RNNoise, own thread) ─► 150 Hz high-pass ─► speech gate
          ─► mic focus ─► compression ─► own-voice reduction ─► presence (+4 dB above 1.4 kHz)
          ─► boost + ear balance ─► limiter (−1 dBFS) ─► earphones
          └─► 7 kHz low-pass ─► 16 kHz ─► Whisper captions
```

Everything after the microphone runs in C++ (`app/src/main/cpp/`). The audio streams use Google's Oboe library
in full-duplex mode at 48 kHz.

## Safety

An earlier version raised the media volume on start and could feed the phone speaker back into its own
microphone. v1.4.0 removes all three causes:

- starting a listening session preserves the media volume you set;
- there is no fallback engine — if the native engine cannot start, nothing plays;
- output is muted when it would go to the phone's own speaker or earpiece, including when you pick one by hand.

The native stream opens muted. The service resolves Oboe’s routed device ID and approves a recognized external output. The audio callback checks that the current route still matches that approval before writing playback samples. An unknown, mirrored or built-in route stays muted. Capture and recording continue.

## How it works

### One callback carries every sample
The output stream owns the only audio callback; Oboe's `FullDuplexStream` reads the microphone inside it, so input
and output share one clock. Each block goes through the denoiser, then the speech chain, then to the earphones.

<!-- src: app/src/main/cpp/hark_audio_engine.cpp -->
```cpp
oboe::DataCallbackResult HarkAudioEngine::processDuplex(
        const float *input, int numInputFrames,
        float *output, int numOutputFrames) {
    // …
    // Input-gain slider first, so the denoiser and every level threshold downstream see
    // the mic at the level the user dialled in.
    float inGain = mInputGain.load(std::memory_order_acquire);
    for (int i = 0; i < n; ++i) mInBuf[i] = std::clamp(input[i] * inGain, -1.0f, 1.0f);

    // Denoise. mDryBuf comes back delayed to line up with mWetBuf, so the chain can mix them.
    if (mDebugBypass >= 1) {
        for (int i = 0; i < n; ++i) { mDryBuf[i] = mInBuf[i]; mWetBuf[i] = mInBuf[i]; }
    } else {
        mEnhancer.process(mInBuf, mDryBuf, mWetBuf, n);
    }
    // …
    if (mDebugBypass >= 2) {
        for (int i = 0; i < n; ++i) { mOutL[i] = mInBuf[i]; mOutR[i] = mInBuf[i]; }
    } else {
        mChain.process(mDryBuf, mWetBuf, n, params, mOutL, mOutR);
    }

    // A muted stream may still record the processed signal. The playback meter stays at zero.
    const int32_t route = routedOutput();
    const bool muted = route <= 0 || route != mApprovedDevice.load();
    for (int i = 0; i < n; ++i) {
        float l = mOutL[i];
        float r = mOutR[i];
        mMonoOut[i] = 0.5f * (l + r); // mono copy for the output recorder
        if (muted) continue;          // output buffer was already zeroed by FullDuplexStream
    // …
    }
    // …
    return oboe::DataCallbackResult::Continue;
}
```
Full code: [hark_audio_engine.cpp, lines 370–462](app/src/main/cpp/hark_audio_engine.cpp#L370-L462)

The `mDebugBypass` branches are bench switches, set only with `adb shell setprop debug.hark.bypass`. They were used
to prove the frame loss described next.

### Noise removal runs on its own thread
RNNoise (the vendored model, three 384-unit GRU layers) is too slow for the audio thread on a phone. Measured on a
Redmi `2311DRK48I` with it inside the callback: the callback used 87.4 % of real time and the engine received
23,693 microphone frames per second instead of 48,000. With the denoiser skipped: 2.5 % and 45,127 frames per
second. So the denoiser now runs on a worker thread pinned to the fastest cores:

<!-- src: app/src/main/cpp/enhance/audio_enhancer.cpp -->
```cpp
void workerLoop() {
    pinToFastCores();
    const int64_t mask = A_RING - 1;
    int64_t consumed = produced.load();
    float frame[F];
    while (run.load(std::memory_order_acquire)) {
        const int64_t w = written.load(std::memory_order_acquire);
        // Too far behind to be useful (or the input ring has lapped us): jump to the
        // newest whole frame. The skipped stretch is played un-denoised by process().
        if (w - consumed > 3 * F) {
            consumed = (w / F) * F - F;
            validFrom.store(consumed, std::memory_order_release);
        }
        if (w - consumed >= F) {
            for (int32_t t = 0; t < F; ++t) frame[t] = aIn[(consumed + t) & mask] * 32768.0f;
            vad.store(rnnoise_process_frame(rnnoise, frame, frame), std::memory_order_release);
            for (int32_t t = 0; t < F; ++t) aOut[(consumed + t) & mask] = frame[t] / 32768.0f;
            consumed += F;
            produced.store(consumed, std::memory_order_release);
        } else {
            sleepMicros(500);
        }
    }
}
```
Full code: [audio_enhancer.cpp, lines 106–129](app/src/main/cpp/enhance/audio_enhancer.cpp#L106-L129)

The audio thread only moves samples. It always reads the output a fixed 1,920 samples (40 ms) after the input, and
mixes it with the input delayed by the same amount. If the worker is late, that stretch is played without noise
removal instead of being dropped:

<!-- src: app/src/main/cpp/enhance/audio_enhancer.cpp -->
```cpp
void AudioEnhancer::process(const float* in, float* dry, float* wet, int32_t numFrames) {
    // …
    if ((m == NrMode::Rnnoise || m == NrMode::Both) && mImpl->rnnoise) {
        // …
        if (s.async) {
            // The worker thread denoises; this thread only moves samples. The output for
            // input position p is taken exactly ASYNC_LATENCY samples later. If the worker
            // has not delivered it by then, the (equally delayed) un-denoised sample is
            // used for that stretch, so audio is never dropped or stalled.
            // …
            for (int32_t i = 0; i < numFrames; ++i) {
                const float x = in[i];
                const int64_t p = s.pos;
                s.dryRing[p & dmask] = x;
                s.aIn[p & amask] = x;
                s.pos = p + 1;
                s.written.store(p + 1, std::memory_order_release);

                const int64_t src = p - Impl::ASYNC_LATENCY;
                // …
                const float d = s.dryRing[src & dmask];
                const int64_t k = src + Impl::ALGO;
                dry[i] = d;
                // …
                if (k >= validFrom && k < produced) {
                    wet[i] = s.aOut[k & amask];
                } else {
                    wet[i] = d;
                    ++missed;
                }
            }
            // …
            return;
        }
    // …
    }
// …
}
```
Full code: [audio_enhancer.cpp, lines 233–330](app/src/main/cpp/enhance/audio_enhancer.cpp#L233-L330)

The fixed delay on the dry signal matters. v1.3.0 mixed the denoised signal with the *undelayed* microphone: the
same voice twice, 30 ms apart. Measured on clean speech, that mix had 15.3 dB of response ripple between 300 and
3,000 Hz; the delay-matched mix has 0.7 dB.

### Compression and own-voice reduction
A phone microphone records a talker at conversational distance near −50 dBFS and your own voice much louder. The
compressor gives soft sound the most gain and loud sound the least; the own-voice stage then turns down anything
far above a normal talker — 2 dB down for every dB over the threshold.

<!-- src: app/src/main/cpp/dsp/speech_chain.h -->
```cpp
void process(const float *dry, const float *wet, int32_t n, const ChainParams &p,
             float *outL, float *outR) {
    // …
    for (int32_t i = 0; i < n; ++i) {
        // …
        // Own-voice ducker. With one microphone the only cue that a sound is the
        // wearer's own voice is that it is much louder than anyone else's, so sound
        // above the threshold is turned DOWN, 2 dB per dB over it, up to the slider's
        // depth. Detected here (before compression changes the levels) and applied
        // after the WDRC. It also ducks any other loud, close sound.
        float ownGain = 1.0f;
        if (ownAmount > 0.001f) {
            const float a = std::fabs(x);
            mOwnEnv += (a > mOwnEnv ? mOwnAtk : mOwnRel) * (a - mOwnEnv);
            const float over = linToDb(mOwnEnv) - p.ownVoiceThresholdDb;
            if (over > 0.0f) ownGain = dbToLin(-std::min(ownMaxDb, kOwnVoiceSlope * over));
        }

        // WDRC. Soft sounds get the full gain, gain falls smoothly as level rises, and
        // loud sounds (the wearer's own voice) are turned down. The gain curve is
        // continuous in level; the old one stepped by +8 dB at a threshold.
        if (dyn > 0.001f) {
            const float a = std::fabs(x);
            mWdrcEnv += (a > mWdrcEnv ? mWdrcAtk : mWdrcRel) * (a - mWdrcEnv);
            const float levelDb = linToDb(mWdrcEnv);
            float gDb;
            if (levelDb < kWdrcExpandDb) {
                gDb = std::max(0.0f, wdrcMaxDb - (kWdrcExpandDb - levelDb));
            } else if (levelDb <= kWdrcKneeLoDb) {
                gDb = wdrcMaxDb;
            } else {
                gDb = std::max(wdrcMinDb, wdrcMaxDb - wdrcSlope * (levelDb - kWdrcKneeLoDb));
            }
            x *= dbToLin(gDb);
        }
        x *= ownGain;
    // …
    }
}
```
Full code: [speech_chain.h, lines 126–224](app/src/main/cpp/dsp/speech_chain.h#L126-L224)

On a synthetic test scene (a talker at −50 dBFS, your voice at −30 dBFS, +12 dB boost), own-voice reduction at
50 % brought your voice level with the other talker (0.6 dB apart); at 100 % your voice ended 6.2 dB below.
With one microphone the only cue is loudness, so a loud sound right next to the phone is turned down as well.

## Measured, not assumed

The DSP code has no Android dependency, so the exact code that runs in the app can be run over WAV files. The
harness in [`app/src/main/cpp/tests/`](app/src/main/cpp/tests/README.md) is built for arm64 with the NDK and runs
on a phone over `adb`. The numbers in this README come from it and from the app's own stream statistics.

| Measurement | v1.3.0 | v1.4.0 |
|---|---|---|
| Ripple of the noise-removal mix, 300–3,000 Hz | 15.3 dB | 0.7 dB |
| Talker at −50 dBFS, output level (0 dB boost) | −60.6 dBFS | −41.1 dBFS |
| Gap between your voice and the other talker | 34.1 dB | 11.6 dB |
| Output peak at +24 dB boost | — | −1.01 dBFS |

The v1.3.0 column comes from a Python port of the old chain run on the same scene. Not yet measured on a phone:
whether the worker thread keeps up (the app logs this as `denoiserMissedFrames` in its `Stream stats` line).

## Live captions

Turn on **Enable live captions** in Settings and download a model. The microphone feed is low-passed at 7 kHz,
resampled to 16 kHz and passed to whisper.cpp on the phone.

| Model | Download size |
|---|---|
| Tiny (Fastest) — `ggml-tiny.en-q8_0` | 41.5 MiB |
| Base (Standard) — `ggml-base-q8_0` | 78.0 MiB |
| Base English (Improved) — `ggml-base.en-q8_0` | 78.0 MiB |
| Turbo (Flagship Only) — `ggml-large-v3-turbo-q5_0` | 547.4 MiB |

## Build

```console
$ ./gradlew :app:assembleDebug
$ ./gradlew :app:testDebugUnitTest
```

The APK lands in `app/build/outputs/apk/debug/`. The native build needs NDK `31.0.16996043` and CMake `4.1.2`;
the first build compiles the 724,231-line RNNoise weight table and takes several minutes. Exact setup:
[docs/BUILD.md](docs/BUILD.md).

| Tool | Version (from the build files) |
|---|---|
| Android Gradle Plugin | 9.5.3 |
| Kotlin | 2.5.0 |
| Compose BOM | 2026.12.00 |
| Oboe | 1.11.2 |
| Hilt | 2.61 |
| compileSdk / minSdk | 37.2 / 28 |

## Structure

| Path | Owns | Lines |
|---|---|---:|
| `app/src/main/cpp/hark_audio_engine.{h,cpp}` | Oboe streams, the callback, stream statistics | 656 |
| `app/src/main/cpp/dsp/speech_chain.h` | high-pass, speech gate, compression, own-voice reduction, limiter | 265 |
| `app/src/main/cpp/enhance/audio_enhancer.{h,cpp}` | RNNoise wrapper and its worker thread | 436 |
| `app/src/main/cpp/jni_bridge.cpp`, `whisper_bridge.cpp` | Kotlin ↔ C++ | 474 |
| `app/src/main/cpp/wav_recorder.h` | lock-free WAV recording for the Record button | 106 |
| `app/src/main/cpp/tests/` | offline harness (C++ runner + Python measurements) | 338 |
| `app/src/main/cpp/enhance/rnnoise/`, `whisper/` | vendored RNNoise and the whisper.cpp / ggml CPU sources | — |
| `app/src/main/java/…/hark/audio/` | engine wrapper, device lists, output routes | 1,092 |
| `app/src/main/java/…/hark/service/` | foreground service: start/stop, routing, safety, captions loop | 835 |
| `app/src/main/java/…/hark/ui/` | Compose screens and view-models | 3,601 |
| `app/src/main/java/…/hark/data/` | DataStore settings, Room caption history, model downloads | 472 |

The app is Kotlin with Jetpack Compose, Hilt for dependency injection, Room for caption history and DataStore for
settings.

## Contributing and security

For development setup and pull requests, see the [contribution guide](CONTRIBUTING.md). To report a vulnerability privately, see the [security policy](SECURITY.md).

## Credits and licence

Based on [HARK](https://github.com/thivyan-studios/hark-app) by Thivyan Pillay (Thivyan Studios). BSD 3-Clause — see [LICENSE](LICENSE). Bundled: [RNNoise](https://github.com/xiph/rnnoise) — its licence is in
[`app/src/main/cpp/enhance/rnnoise/COPYING`](app/src/main/cpp/enhance/rnnoise/COPYING) — and
[whisper.cpp](https://github.com/ggml-org/whisper.cpp) / ggml, distributed under the [vendored MIT licence](app/src/main/cpp/whisper/LICENSE).
The engine also bundles Google’s Oboe under the [Apache 2.0 licence](app/src/main/cpp/oboe/LICENSE).
