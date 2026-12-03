# AgentX Suite — System Architecture Specification (v1.1.1)

## 1. Architectural Overview

**AgentX Suite** is an offline-first, multi-module Android ecosystem built with Kotlin 2.0.21, Jetpack Compose (Material 3), Room 2.6.1, Coroutines/Flow, Ktor CIO 2.3.12, and native C++ (`llama.cpp` via NDK 27 + CMake 3.22.1).

```text
                            ┌──────────────────────────────────────┐
                            │          AgentX Suite v1.1.1         │
                            └──────────────────┬───────────────────┘
                                               │
               ┌───────────────────────────────┼───────────────────────────────┐
               │                               │                               │
        ┌──────▼──────┐                 ┌──────▼──────┐                 ┌──────▼──────┐
        │    :app     │                 │  :medical   │                 │   :admin    │
        │   AgentX    │                 │AgentX Medical│                │AgentX Serve │
        │ com.agentx  │                 │com.agentx.  │                 │com.agentx.  │
        │             │                 │   medical   │                 │    admin    │
        └──────┬──────┘                 └──────┬──────┘                 └──────┬──────┘
               │                               │                               │
               └───────────────────────┬───────┴───────────────────────────────┘
                                       │
                               ┌───────▼───────┐
                               │     :core     │
                               │com.agentx:core│
                               └───────┬───────┘
                                       │
                        ┌──────────────┴──────────────┐
                        │                             │
                 ┌──────▼──────┐               ┌──────▼──────┐
                 │ Kotlin JVM  │               │   Native    │
                 │ Coroutines  │               │libagentx_   │
                 │ & Frameworks│               │  llama.so   │
                 └─────────────┘               └─────────────┘
```

---

## 2. Actual Module Layout

- **`:core` (`com.agentx.core`)**
  - `cpp/llama_jni.cpp` & `CMakeLists.txt` — Pinned upstream `ggml-org/llama.cpp` (`d38bea34227bbf9069d62fdc239c98ab6e05435a`) with `mtmd` multimodal enabled.
  - `core/inference/` — `LlamaCppNativeBridge`, `LlamaCppInferenceEngine`, `RemoteInferenceEngine`, `GgufMetadataParser`, `ProviderRegistry`, `ProviderRouting`, `DefaultInferenceScheduler`.
  - `core/security/SecureCredentialStore.kt` — Android Keystore AES-256-GCM encryption (with JVM test fallback).
  - `core/device/` — `HardwareProfiler`, `CpuTopologyInspector`, `HapticFeedbackHelper`.
  - `core/rag/` & `core/memory/` — `RagEngine`, `LongTermMemory`.
  - `core/agent/tools/mcp/` — `McpProtocol`, `HttpMcpClient`, `McpServerRegistry`.
  - `core/ota/` — `ComponentManifest`, `OtaComponentRegistry`, `OtaDownloader`, `OtaUpdateManager`, `OtaVerifier`.
  - `core/protocol/` — `AspProtocol`, `StunClient`, `P2PDataChannel` (experimental raw UDP), `PairingPayload`, `QrCodeHelper`, `RendezvousService`.
- **`:app` (`com.agentx`)**
  - `core/inference/` (`LlamaCppEngine`, `HybridInferenceEngine`, `CloudInferenceEngine`, `HuggingFaceDownloader`), `data/local/` (`AgentXDatabase`, `ModelFileManager`, `SettingsPreferencesManager`), `core/agent/` (`Orchestrator`, `ToolRuntime`), `feature/` (`chat`, `models`, `agents`, `teams`, `settings`).
- **`:medical` (`com.agentx.medical`, debug `.debug`)**
  - `intelligence/` (`MedicalDiscipline` [21], `MedicalQueryIntent` [20+], `UrgencyLevel` [3], `ResponseStyle` [5], `AnswerDepth` [5], `MedicalPromptBuilder`, `MedicalQueryClassifier`, `DynamicMedicalKnowledgeManager`).
  - `core/agent/tools/ToolRuntime.kt` (`ClinicalToolExecutor` with 14 peer-reviewed deterministic calculators, `DrugSafetyChecker`, `LabInterpreter`), `data/local/AgentXMedicalDatabase.kt`, `feature/` (`chat`, `models`, `agents`, `teams`, `settings`).
- **`:admin` (`com.agentx.admin`, debug `.debug`)**
  - `server/` (`KtorAgentXServer`, `AgentXAdminServer`, `LocalModelServerEngine`, `ClientManager`, `CloudGeminiGateway`, `TunnelManager`, `PairingManager`, `LocalTlsManager`, `ThermalBatteryManager`, `AgentXNsdHelper`, `EmbeddedWebChatClient`).
  - `service/AgentXServerService.kt` (`android:exported="false"`, `foregroundServiceType="connectedDevice"`).

---

## 3. Concurrency, Native Lifecycle & Networking Notes

- **Single-Flight Native Context:** Native generation runs on `Dispatchers.IO` under mutex protection (`LlamaCppInferenceEngine` / `LlamaCppEngine`). `cancelled` atomic flag + `nativeCancel` interrupt decoding cooperatively.
- **Storage Discovery:** `:app`, `:medical`, and `:admin` combine SAF file staging (`ModelFileManager`) with `MANAGE_EXTERNAL_STORAGE` / `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`) to scan `/sdcard/Download` and `/sdcard/Documents` for `.gguf` weights via POSIX paths.
- **Networking Boundaries:** Ktor CIO listens on HTTP `:8080`. Encrypted external access uses Pinggy SSH reverse port-forwarding (`TunnelManager`), while `LocalTlsManager` currently provides fingerprint/SSLContext helpers without an active port `8443` listener, and `P2PDataChannel` operates over unencrypted UDP.
