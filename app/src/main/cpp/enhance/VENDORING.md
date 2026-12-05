# Noise reduction dependencies

The app and offline DSP harness build the same RNNoise sources. `AudioEnhancer` supplies 480-sample frames at 48 kHz. The live engine runs RNNoise on a worker thread and aligns its output with the dry signal before mixing.

The [source pin](rnnoise/UPSTREAM) records the Xiph commit. The original app already used fixes newer than RNNoise's v0.2 tag. The updater follows Xiph's default branch, reads the model digest from that revision and verifies the downloaded archive against its SHA-256 before importing the generated C weights.

Run `python3 update_dependencies.py --dry-run` from the repository root to inspect all upstream versions, or `python3 tools/update_native.py` to refresh the bundled native sources alone. The [offline DSP harness](../tests/README.md) exercises the imported model with the app's processing chain.

## Proposed WebRTC APM (NS + AEC + AGC — biggest win for a hearing app)
Repo: https://gitlab.freedesktop.org/pulseaudio/webrtc-audio-processing (BSD-3)
Prebuilt Android `.so`: https://github.com/Yishiba/chromium_libwebrtc_audio_preprocessing_for_android

1. Either build the standalone module with Meson + Android cross-files for each ABI
   (`arm64-v8a`, `armeabi-v7a`, `x86_64`), or drop a prebuilt static/shared lib under
   `enhance/webrtc/libs/<ABI>/` and headers under `enhance/webrtc/include/`.
2. Add a CMake target for the APM library and link it to the native engine.
3. Configure APM in `audio_enhancer.cpp` and feed `apm->ProcessStream(...)` fixed
   **10 ms** frames using `webrtc::StreamConfig` (480 samples at 48 kHz mono).
4. **AEC note:** to cancel the device's own output leaking into the mic you must also call
   `apm->ProcessReverseStream()` with the playback signal. The current engine is a monitor
   loop (mic→speaker); feed the output block as the reverse stream for true echo control.

## Ordering
`NrMode::Both` = WebRTC front-end (HPF/AEC/AGC/NS) **then** RNNoise, matching the recommended
chain. WebRTC's AEC/AGC tame leakage and level swings that a pure denoiser ignores; RNNoise
then removes residual broadband/non-stationary noise.

## Verifying it's active
`AudioEnhancer::isNeuralAvailable()` returns true only when a macro is defined. Surface it in
diagnostics so QA can confirm the denoiser is compiled in (logged at `configure()`).

## Phase-2+ upgrade path
For higher quality than RNNoise, evaluate **GTCRN via sherpa-onnx** (ONNX Runtime Mobile,
~48K params, Android-ready) or **DeepFilterNet** (full-band). These use a different runtime
(ONNX) rather than a C drop-in, so they'd be a sibling backend behind a new `NrMode`.
