# AFS Math Lab

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-24%2B-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-36.1-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](gradle/libs.versions.toml)
[![Gradle](https://img.shields.io/badge/Gradle-9.3.1-02303A?logo=gradle&logoColor=white)](gradle/wrapper/gradle-wrapper.properties)

> **Note:** After syncing this repository to GitHub, you can optionally add live workflow status and release badges by replacing `<OWNER>/<REPO>` in the URLs below:
> ```markdown
> [![Android CI](https://github.com/<OWNER>/<REPO>/actions/workflows/android-ci.yml/badge.svg)](https://github.com/<OWNER>/<REPO>/actions/workflows/android-ci.yml)
> [![Latest Release](https://img.shields.io/github/v/release/<OWNER>/<REPO>)](https://github.com/<OWNER>/<REPO>/releases/latest)
> ```

**AFS Math Lab** is an offline-first 2D dynamic geometry, function graphing, algebra, and spreadsheet workspace for Android, built with Kotlin and Jetpack Compose and styled after the classic desktop dynamic mathematics workflow.

---

## Key Features

- **Complete 2D Dynamic Geometry Toolset**: 11 classic toolbar tool groups covering selection, points & intersections (including axis snapping and object-axis intersections), lines, perpendicular/parallel/bisector constructions, polygons, circles & arcs, conics, angles & measurements, geometric transformations, sliders/text/LaTeX, and viewport navigation.
- **Reactive DAG Construction Kernel**: Real-time dependency graph evaluation—dragging any free point, slider, or input immediately recalculates dependent lines, intersections, conics, measurements, and algebraic equations.
- **Multi-Pane Classic Desktop Workspace**:
  - **Algebra View** with object-type and dependency grouping, glossy visibility toggles, collapsible Algebra Style Bar, and color-coded math rendering.
  - **Graphics View** with collapsible Style Bar (Axes, Grid, Standard View, Point Capturing, contextual style controls, and Preferences gear menu) and authentic right-click/long-press context menus.
  - **Spreadsheet & Construction Protocol** companion views with live formula evaluation and step-by-step construction replay.
  - **Input Bar** with command autocomplete, Greek/math symbol picker, and LaTeX rendering on canvas and algebra rows.
- **Object Properties & Preferences**: Split-pane Object Properties dialog featuring an object tree, full spectrum color palette, line/point style controls, and advanced visibility/algebra settings.
- **Automatic Session Persistence**: Atomic debounced autosave restores your active construction, viewport coordinates, and workspace state automatically when you reopen the app.
- **Adaptive Layouts**: Scales smoothly across phones, foldables, tablets, and desktop/ChromeOS mouse-and-keyboard environments with edge-to-edge layout support.

---

## Verified Toolchain & Compatibility

| Component | Version |
| :--- | :--- |
| **Android Gradle Plugin (AGP)** | `9.1.1` |
| **Gradle Wrapper** | `9.3.1` |
| **JDK (Build & CI Runtime)** | Eclipse Temurin `21` (min JDK 17) |
| **Compile SDK** | Android 16 (`36`, `minorApiLevel = 1` / `platforms;android-36.1`) |
| **Build Tools** | `36.1.0` |
| **Target SDK** | `36` |
| **Min SDK** | `24` (Android 7.0 Nougat) |
| **UI Framework** | Jetpack Compose + Material 3 |
| **Unit Testing** | JUnit 4 + Robolectric `4.16.1` + Coroutines Test |

---

## Installing from GitHub Releases

1. Open the repository's **Releases** page on GitHub and download the latest `AFSMathLab-vX.Y.Z-release.apk`.
2. *(Optional)* Verify file integrity against `SHA256SUMS.txt`:
   ```bash
   sha256sum -c SHA256SUMS.txt --ignore-missing
   ```
3. Transfer the APK to an Android 7.0+ (API 24+) device and install it (enable **Install unknown apps** for your browser or file manager if prompted).

---

## Building Locally

### Prerequisites

- **JDK 21** (Eclipse Temurin recommended)
- **Android SDK** with:
  - `platforms;android-36.1`
  - `build-tools;36.1.0`
  - `platform-tools`
- `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) environment variable pointing to your Android SDK directory.

### 1. Clone & Prepare Debug Keystore

The project's `debugConfig` expects a local `debug.keystore` at the repository root (gitignored). Decode the included Base64 debug keystore once after cloning:

```bash
git clone https://github.com/<OWNER>/<REPO>.git
cd <REPO>
base64 --decode debug.keystore.base64 > debug.keystore
chmod +x gradlew
```

*(On macOS, use `base64 -D -i debug.keystore.base64 -o debug.keystore`.)*

### 2. Run Unit & Robolectric Tests

```bash
./gradlew :app:testDebugUnitTest
```

### 3. Build Debug APK

```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### 4. Build a Signed Release APK Locally

`app/build.gradle.kts` reads release signing credentials from environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) using key alias **`upload`**:

```bash
KEYSTORE_PATH=/path/to/release-upload.jks \
STORE_PASSWORD="your-store-password" \
KEY_PASSWORD="your-key-password" \
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

---

## GitHub Actions CI/CD & Publishing Releases

This repository ships with two tested GitHub Actions workflows tailored for `ubuntu-latest`, **JDK 21**, **Gradle 9.3.1**, and **Android SDK 36.1**:

1. **Android CI** (`.github/workflows/android-ci.yml`)
   - Runs automatically on every push or pull request targeting `main`/`master` (and via manual dispatch).
   - Installs `platforms;android-36.1` and `build-tools;36.1.0`, bootstraps `debug.keystore`, executes `./gradlew :app:testDebugUnitTest`, builds the Debug APK, generates `SHA256SUMS.txt`, and uploads both the APK and HTML test report as workflow artifacts.
2. **Android Release** (`.github/workflows/android-release.yml`)
   - Runs automatically whenever you push a semantic version tag (`v*`, e.g. `v1.0.0` or `v1.1.0-beta.1`), or manually via **Actions -> Android Release -> Run workflow**.
   - Runs the full unit test suite as a quality gate, builds both signed **Release** and **Debug** APKs, computes `SHA256SUMS.txt`, uploads workflow artifacts, and publishes a **GitHub Release** with auto-generated release notes and downloadable APKs.

### Configuring Release Signing Secrets (Recommended)

To ensure every public release is signed with the same certificate (so Android users can update in-place without uninstalling), generate a release keystore once and store it in GitHub Repository Secrets:

<details>
<summary><strong>Step-by-step: Generate a Release Keystore & Add GitHub Secrets</strong></summary>

1. **Generate a keystore with alias `upload`** *(important: `app/build.gradle.kts` expects `keyAlias = "upload"`)*:
   ```bash
   keytool -genkeypair -v \
     -keystore afs-math-lab-release.jks \
     -alias upload \
     -keyalg RSA \
     -keysize 2048 \
     -validity 10000 \
     -dname "CN=AFS Math Lab, OU=Release, O=AFS Math Lab, L=City, ST=State, C=US"
   ```
   Keep `afs-math-lab-release.jks` backed up safely **outside** the Git repository. Never commit it.

2. **Encode the keystore as a single-line Base64 string**:
   ```bash
   # Linux
   base64 -w 0 afs-math-lab-release.jks

   # macOS
   base64 -i afs-math-lab-release.jks | tr -d '\n'
   ```

3. **Add Repository Secrets** under **GitHub -> Settings -> Secrets and variables -> Actions -> New repository secret**:

   | Secret Name | Value |
   | :--- | :--- |
   | `KEYSTORE_BASE64` | Single-line Base64 output from step 2 |
   | `STORE_PASSWORD` | Keystore password chosen in step 1 |
   | `KEY_PASSWORD` | Key password for the `upload` alias |

</details>

> **Automatic Fallback Behavior:** If these secrets are not yet configured, the Release workflow automatically generates a temporary RSA-2048 keystore (`alias: upload`) and logs a warning annotation so your first release builds without errors. Add the three secrets before distributing ongoing updates so Android recognizes future APKs as upgrades.

### Publishing a New Release

```bash
# 1. Update versionCode / versionName in app/build.gradle.kts and document changes in CHANGELOG.md
# 2. Commit your release preparation changes
git add app/build.gradle.kts CHANGELOG.md
git commit -m "chore(release): prepare v1.0.0"
git push origin main

# 3. Create and push a version tag to trigger the Android Release workflow
git tag -a v1.0.0 -m "Release v1.0.0"
git push origin v1.0.0
```

Tags containing a hyphen (such as `v1.1.0-beta.1` or `v1.1.0-rc.1`) are automatically flagged as **Pre-releases** on GitHub.

---

## Architecture Overview

AFS Math Lab follows a clean, offline-first MVVM architecture with a pure-Kotlin mathematical kernel:

- **Model (`com.example.geogebra.model`)**: Immutable geometric primitives, expressions, tool definitions, style properties, and application preferences.
- **Engine (`com.example.geogebra.engine`)**: Expression parser, symbolic/numeric command parser, intersection solver, snapping engine, and DAG evaluator (`GeoKernel`).
- **Data (`com.example.geogebra.data`)**: Atomic JSON construction serialization, session autosave, and DataStore-backed user preferences.
- **ViewModel (`com.example.geogebra.viewmodel`)**: Centralized `StateFlow` state management, undo/redo history stack, tool state machine, and animation ticks.
- **UI (`com.example.geogebra.ui`)**: Jetpack Compose graphics canvas, LaTeX renderer, Classic 5 toolbar/style bar/context menus, Algebra/Spreadsheet/Protocol panes, and Object Properties dialog.

---

## Documentation & Community

- [Changelog](CHANGELOG.md) — Version history and release notes.
- [Contributing Guide](CONTRIBUTING.md) — Branching, coding conventions, testing, and PR workflow.
- [Security Policy](SECURITY.md) — How to report vulnerabilities responsibly.
- [Code of Conduct](CODE_OF_CONDUCT.md) — Community standards and expectations.

---

## License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for full details.
