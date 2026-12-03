# AgentX Suite — Verified Release & Project Status (v1.1.1)

**Last Verified Audit Date:** November 27, 2026  
**Active Version:** `v1.1.1` (`versionCode = 4` across `:app`, `:medical`, `:admin`; `com.agentx:core:1.1.1`)  
**Default Branch:** `main`

---

## 1. Distribution & GitHub Release Status

- **Latest Published GitHub Release:** [`v1.1.1`](https://github.com/Sharmapank-j/agentX-suite/releases/tag/v1.1.1) (non-debuggable release APKs built via `.github/workflows/android-ci.yml`).
  - `AgentX-v1.1.1.apk` (`com.agentx`, 30,199,967 bytes)
  - `AgentX-Medical-v1.1.1.apk` (`com.agentx.medical`, 30,183,939 bytes)
  - `AgentX-Serve-v1.1.1.apk` (`com.agentx.admin`, 31,212,960 bytes)
  - `SHA256SUMS.txt`
- **GitHub Packages:** `com.agentx:core:1.1.1` published from `:core:publishReleasePublicationToGitHubPackagesRepository`.
- **Signing Status Note:** `release` buildTypes currently use `signingConfigs.getByName("debug")` in `app/build.gradle.kts`, `medical/build.gradle.kts`, and `admin/build.gradle.kts` (valid APK Signature Scheme v2 for sideloading/testing; Play Store submission requires a dedicated release upload keystore).

---

## 2. Automated Test & Build Verification Evidence

- **JVM Unit Test Suite (`./gradlew testDebugUnitTest`):**
  - `:core`: 12 suites, 50 tests (0 failures)
  - `:app`: 26 suites, 106 tests (0 failures)
  - `:medical`: 5 suites, 41 tests (0 failures) — verified with post-audit additions
  - `:admin`: 2 suites, 10 tests (0 failures)
- **Native Build Configuration:**
  - Pinned upstream `ggml-org/llama.cpp` (`d38bea34227bbf9069d62fdc239c98ab6e05435a`) compiled with `-O3 -DNDEBUG` via NDK `27.0.12077973` & CMake `3.22.1` (`arm64-v8a` and `x86_64`).

---

## 3. Physical Hardware Verification Evidence

- **Target Device:** Xiaomi POCO `2201116PI` (`peux_p_in`, Snapdragon 695 5G, `arm64-v8a`, Android 13 API 33, serial `5eb1d795a3b4`).
- **Offline GGUF Acceptance (Nov 8, 2026):** `medimind-v2-q5_k_m.gguf` in Airplane Mode — 50 tokens generated, TTFT `71,324 ms`, `0.205 tok/s`, `1,427 MB` Total PSS, `37.7°C` battery (`docs/LLAMA_CPP_ANDROID.md`).
- **Interactive Multi-App Report (Nov 9, 2026):** 13 checks passed across AgentX, AgentX Medical, and AgentX Serve (`assets/device_tests/live_device_test_report.json`).
- **v1.1.1 Release APK Smoke Install (Nov 20, 2026):** Installed and concurrently launched `com.agentx`, `com.agentx.medical`, and `com.agentx.admin` (`versionCode=4`, `versionName=1.1.1`, `application-debuggable` absent).

---

## 4. Known Engineering Items Still Open for Future Releases

1. Configure a dedicated production signing keystore (separate from `signingConfigs.getByName("debug")`) prior to Play Store distribution.
2. Mount a real PKCS12/X.509 HTTPS listener in Ktor CIO if direct LAN TLS on port `8443` is required without Pinggy SSH tunneling.
3. Add DTLS/AEAD encryption and token verification to `P2PDataChannel` (currently experimental unencrypted UDP) or disable remote UDP inference by default.
4. Restrict `android:allowBackup="true"` and migrate broad `MANAGE_EXTERNAL_STORAGE` usage toward SAF-only flows if targeting Google Play policy compliance.
5. Add Android instrumentation (`androidTest`) tests for end-to-end Compose UI and native JNI execution on CI emulators.
