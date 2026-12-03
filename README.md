# AgentX Suite v1.1.1 — Offline-First AI Ecosystem for Android

[![Android CI](https://github.com/Sharmapank-j/agentX-suite/actions/workflows/android-ci.yml/badge.svg)](https://github.com/Sharmapank-j/agentX-suite/actions/workflows/android-ci.yml)
[![Version](https://img.shields.io/badge/version-v1.1.1-00E5FF.svg)](CHANGELOG.md)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Architecture](https://img.shields.io/badge/architecture-Multi--Module%20Kotlin-8E24AA.svg)](docs/ARCHITECTURE.md)
[![Security](https://img.shields.io/badge/security-Keystore%20AES--256--GCM-00C853.svg)](SECURITY.md)

**AgentX Suite** is an offline-first, multi-module artificial intelligence ecosystem engineered for Android devices. Powered by a pinned upstream `llama.cpp` native build (`libagentx_llama.so` compiled via NDK 27 + CMake 3.22.1 with `mtmd` multimodal support), the suite executes quantized `.gguf` language and vision models locally on device hardware with zero telemetry and optional LAN/WAN edge serving.

---

## The Three Applications (+ Shared Core Library)

| Module / App | Role & Package ID | Verified Capabilities |
| :--- | :--- | :--- |
| **AgentX** (`:app`) | Flagship AI Assistant<br>`com.agentx` | • Local `.gguf` discovery, SAF staging (`ModelFileManager`), and mutex-guarded hot-swapping<br>• Multimodal vision inference (`llama-clip` / `mmproj-*.gguf`) and optional cloud Gemini fallback<br>• Multi-agent workflows, structured tool calling, and strict per-conversation memory isolation<br>• Hardware profiler (TTFT, tokens/sec, `/proc/meminfo` & `/proc/self/statm` RSS, thermal state)<br>• Edge-to-edge Material 3 UI with light/dark themes and responsive IME navigation |
| **AgentX Medical** (`:medical`) | Clinical Decision-Support & Education<br>`com.agentx.medical` *(debug: `.debug`)* | • Offline-first clinical education & decision-support tool with explicit non-diagnostic disclaimers<br>• 21 clinical disciplines, 20+ query intents, 3 urgency tiers, and 5×5 Style × Depth matrix<br>• **14 deterministic clinical calculators** with peer-reviewed literature references (`Cockcroft-Gault`, `CKD-EPI 2021 eGFR`, `Anion Gap + Δ/Δ`, `Corrected Ca`, `CHA₂DS₂-VASc`, `HAS-BLED`, `Corrected Na`, `Serum Osmolality`, `QTc Bazett/Fridericia`, `Wells DVT`, `Wells PE`, `CURB-65`, `APGAR`, `BMI/BSA Mosteller`)<br>• Curated `DrugSafetyChecker` (20 interaction pairs, 10 black-box warnings) & `LabInterpreter` (25 reference intervals)<br>• Modular OTA component update engine (`OtaUpdateManager` + `DynamicMedicalKnowledgeManager`) |
| **AgentX Serve** (`:admin`) | On-Device Edge AI Server & Gateway<br>`com.agentx.admin` *(debug: `.debug`)* | • Embedded Ktor CIO OpenAI-compatible HTTP/SSE server (port `8080`): `/health`, `/v1/models`, `/v1/chat/completions`, `/asp/v1/profile`<br>• In-app SSH reverse port-forwarding (`TunnelManager` via JSch to `free.pinggy.io` / `a.pinggy.io` port 443/22) for cross-network HTTPS access<br>• Zero-Trust API key auth (`ClientManager` + Room DB); public WAN requests with static dev key rejected<br>• Dynamic CPU thread allocation (`1..cores`, default `max(1, cores - 1)`) and thermal throttling (`>42°C`)<br>• OTA Distribution Hub (`/ota/manifest.json`, `/ota/download/{id}`) and embedded HTML web chat UI |
| **AgentX Core** (`:core`) | Shared Library<br>`com.agentx:core:1.1.1` | • Native C++ JNI bridge (`LlamaCppNativeBridge` + `llama_jni.cpp`) for `arm64-v8a` and `x86_64`<br>• Binary `GgufMetadataParser`, `HardwareProfiler`, `SecureCredentialStore` (Android Keystore AES-256-GCM)<br>• `RagEngine`, `LongTermMemory`, `HttpMcpClient`, `OtaVerifier`, `StunClient`, `RendezvousService`, and `P2PDataChannel` |

---

## Verified Architecture & Network Behavior

1. **Local GGUF Inference (`libagentx_llama.so`):**
   - Pinned to upstream `ggml-org/llama.cpp` commit `d38bea34227bbf9069d62fdc239c98ab6e05435a` with `-O3 -DNDEBUG` and ARMv8.2-A DotProd/FP16 optimizations on `arm64-v8a`.
   - CPU-first execution using `LLAMA_LOAD_MODE_MMAP` and a conservative 10-minute generation wake lock safeguard.
2. **Cross-Network Serving & Transport Boundaries:**
   - **LAN HTTP/SSE:** Ktor CIO binds `0.0.0.0:8080` when `enableLan = true` (or `127.0.0.1:8080` when disabled) and advertises `_agentx-serve._tcp` via Android `NsdManager`. Note: `LocalTlsManager` generates a local RSA-2048 fingerprint and `SSLContext` helper, while Ktor currently serves plaintext HTTP on `:8080`.
   - **Encrypted WAN Tunneling:** `TunnelManager` establishes an outbound SSH reverse tunnel via JSch to Pinggy (`port 443` SSL / `port 22`) exposing a public `https://` endpoint without inbound router ports.
   - **Experimental UDP P2P & Cloud Rendezvous:** `PairingManager` discovers reflexive UDP addresses via `StunClient` (`stun.l.google.com:19302`) and exchanges 6-digit pairing tickets via `RendezvousService` (`kvdb.io`). Note that `P2PDataChannel` streams raw UDP JSON packets (without DTLS-SRTP encryption); use the Pinggy HTTPS tunnel when end-to-end WAN transport encryption is required.
3. **Storage & Permissions Disclosure:**
   - Uses Storage Access Framework (`ModelFileManager`) plus `MANAGE_EXTERNAL_STORAGE` / `READ_EXTERNAL_STORAGE` (maxSdk 32) to discover user `.gguf` weights in `/sdcard/Download` and `/sdcard/Documents`.
   - Zero telemetry SDKs (no Firebase, Crashlytics, Mixpanel, or ad networks). See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) and [SECURITY.md](SECURITY.md) for the exact manifest-verified permission and security posture.

---

## Physical Device Verification Evidence

Verification was recorded on physical Xiaomi POCO `2201116PI` hardware (Snapdragon 695 5G, `arm64-v8a`, Android 13 API 33, serial `5eb1d795a3b4`) using `medimind-v2-q5_k_m.gguf` (1,125,050,016 bytes, `Q5_K_M`):

* **Strict Offline Stress Benchmark (Nov 8, 2026 — [docs/LLAMA_CPP_ANDROID.md](docs/LLAMA_CPP_ANDROID.md)):**
  * Environment: Airplane Mode (`airplane_mode_on: 1`), `n_ctx=4096`, `n_threads=4`, prompt `"Describe the structure and biological function of hemoglobin in detail."`
  * Measured: **50 tokens generated**, TTFT `71,324 ms`, duration `243,926 ms`, throughput `0.205 tok/s`, `1,427 MB` Total PSS / `1,527 MB` RSS (`1,093 MB` mmap), battery `37.7°C` (Thermal Status `0`).
* **Interactive UI & Serve Live Report (Nov 9, 2026 — [assets/device_tests/live_device_test_report.json](assets/device_tests/live_device_test_report.json)):**
  * AgentX Turn 1 (`241 tok` @ `8.6 t/s`), AgentX Turn 2 (`242 tok` @ `8.5 t/s`), AgentX Medical consult (`211 tok` @ `8.5 t/s`), AgentX Serve `GET /v1/models` 200 OK & Zero-Trust auth check passed.
* **v1.1.1 Release Binary Verification (Nov 20, 2026):**
  * Non-debuggable release APKs (`com.agentx`, `com.agentx.medical`, `com.agentx.admin`, `versionCode=4`, `versionName=1.1.1`) verified with `apksigner` (APK Signature Scheme v2), installed cleanly via `adb install -r`, and launched concurrently on `5eb1d795a3b4`.

---

## Multi-Module Structure

```text
AgentX/
├── :core      Native llama.cpp JNI bridge, GGUF parser, OTA verifier, RAG, Keystore crypto, STUN/UDP P2P
├── :app       AgentX flagship assistant (local/cloud inference, multimodal chat, agents, tools)
├── :medical   AgentX Medical (25-matrix clinical prompting, 14 calculators, drug/lab tools, OTA pack)
└── :admin     AgentX Serve (Ktor CIO OpenAI server, JSch Pinggy tunnel, Room auth, web chat UI)
```

---

## Documentation Index

- [Architecture Specification](docs/ARCHITECTURE.md) — Module topology, native `llama.cpp` JNI lifecycle, and threading model.
- [Implementation Status Matrix](docs/IMPLEMENTATION_STATUS.md) — Current feature-by-feature verified status (`v1.1.1`).
- [Release Status](docs/RELEASE_STATUS.md) — Verified GitHub Release `v1.1.1` binaries, SHA-256 checksums, and CI status.
- [Security Specification](SECURITY.md) (mirrored in [docs/SECURITY.md](docs/SECURITY.md)) — Threat model, Android Keystore AES-256-GCM, and honest residual risks.
- [Privacy Policy](PRIVACY_POLICY.md) — Zero-telemetry stance, local-first storage, and manifest-verified permissions.
- [Regulatory & Clinical Disclaimer](DISCLAIMER.md) — Non-diagnostic status, LLM limitations, and clinical judgment mandate.
- [Networking & Tunneling Guide](docs/NETWORKING.md) — LAN Ktor server, Pinggy SSH reverse tunnel, Rendezvous, and experimental UDP P2P.
- [Local GGUF & Vision Guide](docs/LOCAL_GGUF_GUIDE.md) — `.gguf` / `mmproj` deployment, memory limits, and hardware profiling.
- [Brand Guidelines](docs/BRAND_GUIDELINES.md) & [Design System](docs/DESIGN_SYSTEM.md) — Neural-X icon specs, M3 colorways, and UI components.
- [Development](docs/DEVELOPMENT.md), [Testing](docs/TESTING.md), [Contributing](CONTRIBUTING.md), & [Changelog](CHANGELOG.md).

---

## Building and Testing

### Prerequisites
- Android Studio Ladybug or newer
- JDK 21 (Temurin / OpenJDK)
- Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 26`, Build Tools `34.0.0`+)
- CMake `3.22.1` and Android NDK `27.0.12077973`

### Commands

```bash
# Execute all unit tests across all 4 modules (45 test suites, 207 tests)
./gradlew testDebugUnitTest

# Assemble non-debuggable release APKs for all three applications
./gradlew :app:assembleRelease :medical:assembleRelease :admin:assembleRelease
```

Release APK outputs:
- `app/build/outputs/apk/release/app-release.apk` (`AgentX-v1.1.1.apk`)
- `medical/build/outputs/apk/release/medical-release.apk` (`AgentX-Medical-v1.1.1.apk`)
- `admin/build/outputs/apk/release/admin-release.apk` (`AgentX-Serve-v1.1.1.apk`)

---

## Medical Disclaimer

**AgentX Medical is an educational and clinical decision-support development tool. It is not a certified medical device and does not provide formal medical diagnoses or replace licensed clinical judgment.** All deterministic calculators include peer-reviewed literature citations, yet clinicians must independently verify outputs against authoritative institutional protocols. See [DISCLAIMER.md](DISCLAIMER.md).

---

## License

Licensed under the Apache 2.0 License ([LICENSE](LICENSE)). Upstream `llama.cpp` components are licensed under the MIT License ([NOTICE](NOTICE)).
