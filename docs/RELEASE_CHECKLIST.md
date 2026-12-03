# AgentX Suite — Verified Release Audit Checklist (v1.1.1)

**Audit Date:** November 27, 2026  
**Target Version:** `v1.1.1` (`versionCode = 4`)

| Category | Verification Item | Audit Status | Verified Evidence / Honest Notes |
|---|---|---|---|
| **1. Build & CI/CD** | Gated CI workflow on `v*` tags | ✅ VERIFIED | `.github/workflows/android-ci.yml` executes `testDebugUnitTest`, `assembleRelease`, `:core:publishRelease...`, and `softprops/action-gh-release@v2`. |
| | Non-debuggable release APKs | ✅ VERIFIED | Verified via `aapt2 dump badging` (`com.agentx`, `com.agentx.medical`, `com.agentx.admin`, `versionCode=4`, `versionName=1.1.1`, `application-debuggable` absent). |
| | APK Signature Scheme v2 | ✅ VERIFIED | Verified via `apksigner` (`Number of signers: 1`, `v2 scheme: true`). *(Uses Gradle debug signing config; dedicated upload keystore needed before Play Store submission.)* |
| **2. Automated Tests** | Unit test execution across all 4 modules | ✅ VERIFIED | `./gradlew testDebugUnitTest` passes across 45 suites (207 unit tests total across `:core`, `:app`, `:medical`, `:admin`). |
| | Android Instrumentation (`androidTest`) | ⚠️ NOT PRESENT | No `src/androidTest/` directories exist yet; on-device checks performed via ADB scripts and manual smoke runs. |
| **3. Native Inference** | Upstream `llama.cpp` C++ build (`libagentx_llama.so`) | ✅ VERIFIED | Compiled via NDK `27.0.12077973` & CMake `3.22.1` for `arm64-v8a` & `x86_64` with `mtmd` vision enabled. |
| | Physical device offline `.gguf` execution | ✅ VERIFIED | Verified on `2201116PI` (`5eb1d795a3b4`) in Airplane Mode (`docs/LLAMA_CPP_ANDROID.md`, `assets/device_tests/live_device_test_report.json`). |
| **4. Clinical Safety** | 14 deterministic clinical calculators | ✅ VERIFIED | Verified with peer-reviewed literature references (`ClinicalCalculatorsTest.kt`, 16 tests). |
| | EBM prompt & non-diagnostic disclaimers | ✅ VERIFIED | Anti-fabrication EBM guardrails in `MedicalPromptBuilder.kt`; UI disclaimers in `MedicalChatViewModel` & `DISCLAIMER.md`. |
| **5. Security & Privacy** | Android Keystore AES-256-GCM secrets | ✅ VERIFIED | `SecureCredentialStore.kt` (`SecureCredentialStoreTest.kt`, 3 tests). |
| | Zero-Trust Serve Auth & WAN guard | ✅ VERIFIED | `ClientManager.kt` rejects static dev key on public WAN IPs (`AgentXServerServingTest.kt`, 4 tests). |
| | Canonical path traversal checks | ✅ VERIFIED | `ModelFileManager.kt` (`:app` & `:medical`) + `OtaVerifier.kt` sanitize IDs/filenames and enforce canonical directory prefixes. |
| | Scoped storage vs broad storage permission | ⚠️ HONEST NOTE | `MANAGE_EXTERNAL_STORAGE` is declared in manifests for POSIX `.gguf` scanning alongside SAF staging (documented transparently in `PRIVACY_POLICY.md` and `SECURITY.md`). |
| | Transport TLS / UDP P2P | ⚠️ HONEST NOTE | Encrypted remote transport uses Pinggy SSH/HTTPS tunnel; Ktor runs HTTP `:8080` (`LocalTlsManager` port `8443` not mounted) and `P2PDataChannel` is experimental unencrypted UDP. |
| **6. Documentation** | Root & `docs/` synchronized to `v1.1.1` | ✅ VERIFIED | `README.md`, `PRIVACY_POLICY.md`, `SECURITY.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, and `docs/*` reconciled against codebase reality. |
