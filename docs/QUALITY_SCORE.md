# AgentX Suite — Evidence-Based Engineering Assessment (v1.1.1)

**Evaluation Date:** November 27, 2026  
**Evaluation Target:** AgentX Suite `v1.1.1` (`:core`, `:app`, `:medical`, `:admin`)  
**Method:** Direct inspection of source files, Android manifests, Gradle configs, unit tests, and physical-device logs (replacing unverified legacy `v1.0.0` numeric estimates).

---

## 1. Module Assessment Summary

| Module | Role | Verified Strengths | Documented Gaps / Next Hardening | Status |
|---|---|---|---|---|
| **`:core`** | Native JNI, Crypto, RAG, OTA, P2P | Genuine pinned `llama.cpp` + `mtmd` native build (`libagentx_llama.so`), Keystore AES-256-GCM (`SecureCredentialStore`), strict SHA-256 `OtaVerifier`, 50 passing unit tests. | `P2PDataChannel` uses unencrypted raw UDP JSON packets (needs DTLS/AEAD before untrusted WAN use). | **Release Ready** |
| **`:app`** | Flagship Assistant (`com.agentx`) | Local `.gguf` + `mmproj` vision inference, isolated per-conversation contexts, Gemini cloud fallback, sanitized `ModelFileManager`, 106 passing unit tests. | `MANAGE_EXTERNAL_STORAGE` and `allowBackup="true"` present in manifest. | **Release Ready** |
| **`:medical`** | Clinical Support (`com.agentx.medical`) | 21 disciplines × 20+ intents × 5×5 Style/Depth matrix, 14 deterministic calculators with primary literature citations, `DrugSafetyChecker`, `LabInterpreter`, EBM anti-fabrication guardrails, 41 passing unit tests. | `tool_patient_record` is currently an offline placeholder notice rather than a live Room document index. | **Release Ready (Educational / CDS)** |
| **`:admin`** | Edge AI Server (`com.agentx.admin`) | Ktor CIO HTTP/SSE `:8080`, Zero-Trust Bearer auth + public-WAN key restriction, fail-closed `501` stubs, Pinggy SSH tunnel with 5s keep-alive & IO draining, dynamic CPU threads, 10 passing unit tests. | Port `8443` TLS listener not mounted on Ktor CIO (`LocalTlsManager` is helper-only); Cloudflare/Ngrok enum choices fall back to Pinggy SSH. | **Release Ready (with HTTPS Tunnel)** |

---

## 2. Historical Scorecard Note

An earlier pre-audit draft (`v1.0.0`, Nov 10, 2026) assigned subjective percentage scores (`95.8 / 100`) and claimed features that were either helper-only (`8443` TLS) or experimental (`WebRTC DTLS-SRTP`). Those unverified claims have been removed across project documentation in favor of exact codebase and test evidence recorded above.
