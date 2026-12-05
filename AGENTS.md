# Working on Advance Hearing

## Fork workflow

In this checkout, `origin` is `trinadhthatakula/Advance-Hearing-App` and `upstream` is `ashokvarmamatta/Advance-Hearing-App`. Push topic branches to `origin`. When preparing a contribution, fetch `upstream` and compare the topic branch with the intended PR base. Both repositories default to `prod`, and upstream also has a `dev` branch.

## Code map

- The single `:app` module installs as `com.thivyanstudios.advancehearing`. The Kotlin namespace is `com.thivyanstudios.hark`. The JNI symbols depend on that package name.
- Under `app/src/main/java/com/thivyanstudios/hark/`, `ui/HarkAppContent.kt` wires the Compose screens, `service/AudioStreamingService.kt` controls streaming, routing and the captions loop, and `audio/AudioEngine.kt` calls into native code. The `data/` package owns settings (DataStore), caption history (Room) and Whisper model downloads.
- For the live audio path, start at `HarkAudioEngine::processDuplex` in `app/src/main/cpp/hark_audio_engine.cpp`. RNNoise runs on a worker in `enhance/audio_enhancer.cpp`. The gain, compression, own-voice reduction and final limiter live in `dsp/speech_chain.h`. Keep the denoised and dry signals aligned when changing their mix.
- When changing device routing, preserve the service's feedback protection. It mutes monitoring on built-in speaker and earpiece routes while capture can continue.

## Build and verification

Use the Gradle wrapper with JetBrains JDK 21, Android SDK 37.2, NDK `31.0.16996043` and CMake `4.1.2`. Gradle builds separate APKs for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`. All require Android 9 (API 28) or newer. See [the build guide](docs/BUILD.md).

Run the checked-in wrapper from the repository root.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

For audio changes, [the offline DSP harness](app/src/main/cpp/tests/README.md) runs the production signal chain over WAV files on an arm64 Android device. Its measurements cover signal processing. Live routing, feedback muting and real-time performance require a streaming session on the device.
