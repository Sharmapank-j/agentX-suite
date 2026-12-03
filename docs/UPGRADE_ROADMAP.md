# AgentX Suite: Implementation & Upgrade Roadmap (v1.1.1 Status)

**Last Reconciled:** November 27, 2026  
**Repository:** `https://github.com/Sharmapank-j/agentX-suite`

---

## Completed Milestones (Shipped in v1.0.0 – v1.1.1)

- **Phase 0–1 (Shared `:core` Architecture):** `LLMProvider`, `ProviderRouter`, `InferenceScheduler`, `GgufMetadataParser`, `RagEngine`, `LongTermMemory`, `HttpMcpClient`, `SecureCredentialStore`.
- **Phase 2 (Upstream `llama.cpp` Native Runtime):** Pinned `ggml-org/llama.cpp` (`d38bea34`) compiled via NDK `27.0.12077973` & CMake `3.22.1` as `libagentx_llama.so` (`arm64-v8a`, `x86_64`) with `mtmd` vision projector support and CPU thread configuration.
- **Phase 3–4 (AgentX Serve & Cross-Network Gateway):** Ktor CIO OpenAI REST/SSE server (`:8080`), Room auth/traffic DB (`AdminDatabase`), Zero-Trust public-WAN key filtering, NSD `_agentx-serve._tcp` discovery, and Pinggy SSH reverse tunnel (`TunnelManager`) with window draining & 5s keep-alive.
- **Phase 5 (AgentX Medical Clinical Engine):** 14 deterministic calculators with peer-reviewed literature citations, `DrugSafetyChecker`, `LabInterpreter`, 25-cell Style×Depth matrix, word-boundary query classifier, and EBM anti-fabrication guardrails.
- **Phase 6–7 (OTA Subsystem & UI/Session Hardening):** Cryptographic `OtaUpdateManager`, `DynamicMedicalKnowledgeManager`, strict conversation isolation, edge-to-edge IME navigation, and non-debuggable `v1.1.1` release builds published to GitHub Releases and GitHub Packages (`com.agentx:core:1.1.1`).

---

## Planned / Upcoming Engineering Work (Post-v1.1.1)

1. **Production Release Keystore & Manifest Hardening:** Replace `signingConfigs.getByName("debug")` in release buildTypes with an offline/CI-injected release keystore; configure `allowBackup` / `dataExtractionRules`.
2. **Encrypted Direct Transport (`8443` TLS & AEAD UDP):** Mount a real PKCS12 TLS engine in Ktor CIO for port `8443` and add authenticated encryption (or DTLS) to `P2PDataChannel`.
3. **Live Clinical Document Indexing:** Connect `tool_patient_record` to user-selected SAF clinical PDF/TXT indexing inside `RagEngine`.
4. **Native GPU Offload & Embeddings:** Evaluate Vulkan / OpenCL backends for supported Adreno/Mali SoCs and connect a real GGUF embedding model to `/v1/embeddings` (currently fail-closed HTTP `501`).
5. **Instrumentation CI (`androidTest`):** Add Jetpack Compose UI and native JNI instrumentation tests to `.github/workflows/android-ci.yml`.
