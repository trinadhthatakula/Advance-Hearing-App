# Offline DSP harness

Runs the app's real noise-reduction wrapper (`../enhance/`) and speech chain
(`../dsp/speech_chain.h`) over WAV files, so a DSP change can be measured without a
microphone or a listener. Not part of the app build.

There is no host compiler requirement: the harness is built for arm64 with the NDK and run
on a phone over adb.

## Build (PowerShell or Git Bash; adjust the SDK path)
```
SDK=C:/Users/<you>/AppData/Local/Android/Sdk
$SDK/cmake/4.1.2/bin/cmake.exe -S app/src/main/cpp/tests -B <buildDir> -G Ninja \
  -DCMAKE_MAKE_PROGRAM=$SDK/cmake/4.1.2/bin/ninja.exe \
  -DCMAKE_TOOLCHAIN_FILE=$SDK/ndk/31.0.16996043/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release
$SDK/cmake/4.1.2/bin/cmake.exe --build <buildDir>
```
The first build compiles the large RNNoise weight table and takes a few minutes.

## Make the test scene
```
python dsp_check.py make <farVoice.wav> <ownVoice.wav> <dir>
```
Inputs are any two 48 kHz mono 16-bit speech recordings. Writes `scene.wav` (far talker at
-50 dBFS, own voice at -30 dBFS, pink noise at -62 dBFS plus hum), `clean.wav` and
`scene.json`.

## Run on the phone
```
adb shell mkdir -p /data/local/tmp/harkdsp
adb push <buildDir>/dsp_offline_test <dir>/scene.wav <dir>/clean.wav /data/local/tmp/harkdsp/
adb shell "cd /data/local/tmp/harkdsp && chmod 755 dsp_offline_test \
  && ./dsp_offline_test scene.wav scene 0.75 0.6 0 192 \
  && ./dsp_offline_test clean.wav clean 0.75 0.6 0 192 \
  && ./dsp_offline_test scene.wav sceneb12 0.75 0.6 12 192 \
  && ./dsp_offline_test scene.wav sceneb24 0.75 0.6 24 192"
adb pull /data/local/tmp/harkdsp/<each *_out.wav, *_dry.wav, *_wet.wav> <dir>/
adb shell rm -rf /data/local/tmp/harkdsp
```
Arguments: input, output prefix, noise suppression 0..1, dynamics 0..1, boost in dB, block
size in frames. Input and output files must be in the current working directory or its subdirectories.
The harness writes owner-only WAV files and rejects symlinks and parent-directory traversal. (In Git Bash prefix adb commands with `MSYS_NO_PATHCONV=1`.)

## Measure
```
python dsp_check.py check <dir>
```
Prints: the delay between the dry and denoised signals (must be 0), the comb-filter ripple
of the old and new mix, and far-talker / own-voice / noise levels for the input, the
v1.3.0 chain (a Python port, `legacy_chain`) and the current chain.

A real recording works as input too: the app's Record button writes `mic_input.wav`, which
can be passed to `dsp_offline_test` directly.
