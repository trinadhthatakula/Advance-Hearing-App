# Contributing to Advance Hearing

Development for this fork happens on `dev`. Create a topic branch from the fork’s current `dev` and open your pull request against `trinadhthatakula/Advance-Hearing-App:dev`. Release pull requests promote `dev` to `prod`. [Report security issues privately](SECURITY.md)

## Build and check a change

Install JDK 21 and the Android SDK, NDK, and CMake versions in the version catalog. Use the Gradle wrapper from the repository root. [Build instructions](docs/BUILD.md)

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintRelease
```

For audio changes, describe the device, Android version, and microphone and output routes you tested. Check live monitoring with earphones and confirm that the built-in speaker and earpiece stay muted during capture. The offline DSP harness can also measure changes to the signal chain. [DSP test instructions](app/src/main/cpp/tests/README.md)

For dependency upgrades, run `python3 update_dependencies.py --dry-run` to preview catalog, toolchain, and vendored source updates. Include any upstream notices when updating bundled sources.

## Open a pull request

Explain the user-visible change and list the checks you ran. Include a screenshot for interface changes when it helps reviewers verify the result. Use sample data in screenshots of captions or history.

GitHub reviews dependency changes and runs CodeQL and Android Lint on pull requests. For release pull requests to `prod`, dependency review must pass. CodeQL errors and new security alerts rated High or Critical block the merge. Pushes to `dev` and `prod` also submit the resolved Gradle dependencies to GitHub’s dependency graph.

Advance Hearing is distributed under the upstream BSD 3-Clause license, copyright © 2025 Thivyan Pillay. Preserve the copyright notice, license conditions, and disclaimer when redistributing the project. Bundled components retain their own notices. [Project license](LICENSE) · [RNNoise license](app/src/main/cpp/enhance/rnnoise/COPYING) · [whisper.cpp license](app/src/main/cpp/whisper/LICENSE)
