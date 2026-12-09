# Building Advance Hearing — exact, reproducible setup

This project has a **native C++ layer** (Oboe + whisper.cpp + a vendored 75 MB RNNoise model)
built through CMake/NDK. That native step is what makes a fresh clone slow or "stuck" if the
toolchain isn't pinned. Follow this exactly and the first build is ~3–6 minutes, not hours.

> If a clone got stuck "at NDK" for hours, it was almost always **(a)** Gradle auto‑downloading
> the wrong/missing NDK, or **(b)** the first compile of the 75 MB `rnnoise_data.c` model. Both
> are solved below by pre‑installing the *exact* NDK/CMake and being patient on the first native
> build only (it's cached afterwards).

---

## 1. Exact versions (must match)

| Tool | Version | Notes |
|------|---------|-------|
| JDK | **JBR 21** (Android Studio's bundled `jbr`) | The Gradle daemon uses JBR 21. Java and Kotlin compile to JVM 21 before Android dexing. |
| Android Studio | Latest stable that bundles JBR 21 | We use its `jbr` as `JAVA_HOME`. |
| Gradle | **9.9.3** | Provided by the wrapper (`./gradlew`) — don't install separately. |
| Android Gradle Plugin | **9.5.3** | From `gradle/libs.versions.toml`. |
| Kotlin / KSP | **2.5.0 / 2.3.15** | |
| Compose BOM | **2026.12.00** | |
| Hilt | **2.61** | |
| compileSdk / targetSdk | **37.2 / 37** | Android uses the major API level for the release target SDK. |
| minSdk | **28** | |
| **NDK** | **31.0.16996043** | r31 beta 1, pinned in `gradle/libs.versions.toml`. Must be installed. |
| **CMake** | **4.1.2** | `cmake_minimum_required` in `cpp/CMakeLists.txt`. |
| Native ABIs | **arm64-v8a**, **armeabi-v7a**, **x86_64**, **x86** | Gradle builds one standalone APK per ABI. |

---

Run `python3 update_dependencies.py --dry-run` from the root to check the catalog, Android SDK tools, Gradle and vendored native sources (Python 3.11+ and Git). Omit `--dry-run` to apply updates and regenerate the Gradle wrapper JAR and launchers.

## 2. One‑time setup

### a. Point JAVA_HOME at the Android Studio JBR (JDK 21)
On this developer's Windows machine the JBR lives under the highest‑numbered Android Studio:
```
C:\Users\<you>\AppData\Local\Programs\Android Studio 4\jbr
```
(The number increments as new Studio versions install side‑by‑side — use the newest one that has
`jbr\bin\java.exe`.) Set it for the shell you build in:
```powershell
$env:JAVA_HOME = "C:\Users\<you>\AppData\Local\Programs\Android Studio 4\jbr"
```
Do **not** use a system JDK 23/24 or a `.gradle/jdks` download — they cause cryptic AGP failures.

### b. Install the EXACT NDK + CMake (this prevents the "stuck at NDK" hours)
Don't let Gradle pick — install them yourself with `sdkmanager` so the versions match:
```powershell
# from your Android SDK's cmdline-tools\latest\bin
.\sdkmanager --channel=1 "ndk;31.0.16996043" "cmake;4.1.2" "platforms;android-37.2" "build-tools;37.0.0"
```
Or in Android Studio: **SDK Manager → SDK Tools → tick "Show Package Details"** and select
**NDK 31.0.16996043** and **CMake 4.1.2**, then Apply. If a *different* NDK is already installed,
either install this one too or change the catalog's NDK version in `app/build.gradle.kts` to the one you have.

### c. `local.properties` (created automatically by Android Studio, or write it)
At the project root:
```properties
sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```
> `local.properties` and `app/src/main/assets/adi-registration.properties` are **gitignored
> secrets** — they are *not* in the repo. The app builds without the ADI file (debug).

---

## 3. Build the debug APK

The path contains a space, so on Windows use **PowerShell** (not Git‑Bash) or quote everything:
```powershell
$env:JAVA_HOME = "C:\Users\<you>\AppData\Local\Programs\Android Studio 4\jbr"
cd "D:\...\Advance Hearing App"
.\gradlew assembleDebug
```
Gradle writes the four APKs to `app/build/outputs/apk/debug/` with names such as `app-arm64-v8a-debug.apk`.

- **First build is the slow one** (compiles the 75 MB RNNoise model at `-O0` + whisper.cpp).
  Expect ~3–6 min. Let it finish — it is *not* hung. Subsequent builds are cached (~30 s–2 min).
- Errors‑only check: `.\gradlew assembleDebug 2>&1 | Select-String "^e:|error:|CMake Error|BUILD"`.

---

## 4. Install + run on a device

```powershell
adb devices                          # confirm your phone is listed
adb shell getprop ro.product.cpu.abi  # use the reported ABI in the filename below
adb install -r app\build\outputs\apk\debug\app-arm64-v8a-debug.apk
```
Wireless ADB (no cable): on the phone enable **Developer options → Wireless debugging**, then
`adb pair <ip>:<pairPort>` (enter the code), then `adb connect <ip>:<port>`.

**MIUI / HyperOS (Xiaomi/Redmi/Poco):** in Developer options enable **"Install via USB"** and
**"USB debugging (Security settings)"**, or installs fail with `INSTALL_FAILED_USER_RESTRICTED`.

---

## 5. Troubleshooting the usual suspects

| Symptom | Cause | Fix |
|--------|-------|-----|
| Stuck/very long "at NDK", or `NDK not configured` | wrong/missing NDK | Install `ndk;31.0.16996043` (step 2b) or update the NDK catalog entry. |
| `CMake '4.1.2' was not found` | CMake not installed | Install `cmake;4.1.2` (step 2b). |
| `Unsupported class file major version` / weird AGP crash | JDK too new | Use the **JBR 21** from Android Studio (step 2a). |
| `INSTALL_FAILED_NO_MATCHING_ABIS` on emulator | APK architecture differs from the system image | Select the APK matching `adb shell getprop ro.product.cpu.abi`. |
| `gradlew: command not found` in Git‑Bash with spaced path | shell/path quoting | Use PowerShell, or `"./gradlew"` with the dir quoted. |
| First build "hangs" at `buildCMakeDebug[arm64-v8a]` | compiling the 75 MB model | Wait — one‑time, then cached. |
| `INSTALL_FAILED_USER_RESTRICTED` | MIUI restriction | Enable "Install via USB" in Developer options. |

---

## 6. Native build size

The app links Oboe and the NDK C++ runtime statically into `libhark.so` for each ABI.
The Oboe release and commit are recorded in [oboe/UPSTREAM](../app/src/main/cpp/oboe/UPSTREAM).
`update_dependencies.py` checks for new Oboe releases through the native source updater.

`app/src/main/cpp/enhance/rnnoise/src/rnnoise_data.c` contains the neural noise-suppression
model. The first build compiles this 75 MB source file at `-O0` once per ABI. Subsequent
builds reuse the compiled objects until the model or native build configuration changes.

## 7. Sign the release APKs

Create `keystore.properties` at the repository root and fill in these four fields locally. Use the same signing key as the previous release so Android can update existing installations. Git ignores this file.

```properties
storeFile=
storePassword=
keyAlias=
keyPassword=
```

`storeFile` accepts an absolute path or a path relative to the repository root. On Windows, use forward slashes in the path. Run `./gradlew :app:assembleRelease` and collect the four APKs from `app/build/outputs/apk/release/`. With the file absent or all fields blank, Gradle produces unsigned APKs for inspection. Use `apksigner verify --print-certs <apk>` on each signed APK and compare its certificate SHA-256 digest with the previous release before uploading.
