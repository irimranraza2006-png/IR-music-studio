# IR Music Studio — Android Studio & APK Build Guide

## 1. Opening in Android Studio
1. Open **Android Studio** (Ladybug / Meerkat or newer).
2. Choose **File -> Open** and select the project root folder.
3. Let Gradle sync automatically (JDK 11+ / Android Gradle Plugin 9.1.1).

## 2. Building Debug & Release APK / AAB
- **Debug APK (Testing on Phone):**
  - From Android Studio: **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**
  - Or via terminal:
    ```bash
    ./gradlew :app:assembleDebug
    ```
  - Output: `app/build/outputs/apk/debug/app-debug.apk`

- **Release App Bundle (.aab) for Google Play Store:**
  - From Android Studio: **Build -> Generate Signed Bundle / APK -> Android App Bundle**
  - Or via terminal with keystore env vars (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`):
    ```bash
    ./gradlew :app:bundleRelease
    ```

## 3. Running Optional Online AI Backend (FastAPI + Demucs)
See `/backend/README.md` for running the Python FastAPI server with Demucs/MDX-Net and FFmpeg, then configure the Server URL & API Key inside **Settings -> AI Processing Engine** in the app.
