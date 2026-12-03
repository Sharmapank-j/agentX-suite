# AgentX Testing Strategy & Verified Coverage (v1.1.1)

## 1. JVM Unit Test Suites (`testDebugUnitTest`)

All 4 Gradle modules contain automated JUnit4 / Coroutines / Turbine unit test suites located under `<module>/src/test/java/`:

| Module | Test Directory | Verified Suites | Verified Tests | Scope Covered |
|---|---|---:|---:|---|
| `:core` | `core/src/test/java/` | 12 | 50 | `ProviderRouter`, `InferenceScheduler`, `GgufMetadataParser`, `AspProtocol`, `RagEngine`, `LongTermMemory`, `HttpMcpClient`, `OtaComponentSystem`, `SecureCredentialStore` |
| `:app` | `app/src/test/java/` | 26 | 106 | `ChatViewModel`, multi-agent orchestration, `ToolRuntime`, `ContextManager`, `HuggingFaceDownloader`, `LlamaCppEngine` validation, `CloudModelConfig`, ProGuard serialization |
| `:medical` | `medical/src/test/java/` | 5 | 41 | 14 deterministic clinical calculators + citations (`ClinicalCalculatorsTest`), 25-cell Style×Depth prompt engine (`MedicalIntelligenceEngineTest`), `MedicalChatViewModel`, `DynamicMedicalKnowledgeManager` |
| `:admin` | `admin/src/test/java/` | 2 | 10 | `KtorAgentXServer` / Zero-Trust auth / fail-closed 501 routes (`AgentXServerServingTest`), `LocalModelServerEngine` state & CPU thread clamping (`LocalModelServerEngineTest`) |
| **Total** | | **45** | **207** | **All unit tests executed on JVM** |

### Running All Unit Tests
```bash
./gradlew testDebugUnitTest
```

---

## 2. Instrumentation Tests (`androidTest`)

> **Current Status:** No `src/androidTest/` instrumentation suites are currently present in the repository. On-device UI, JNI `libagentx_llama.so` loading, and Ktor serving have instead been verified through ADB device scripts (`scripts/`) and physical-device test runs recorded in `docs/LLAMA_CPP_ANDROID.md` and `assets/device_tests/live_device_test_report.json`.

---

## 3. Physical Device Verification Scripts (`scripts/`)

Device validation scripts (requiring an attached `arm64-v8a` Android device over ADB and a staged `.gguf` file):
- `scripts/live_device_screen_tester.py`
- `scripts/verify_offline_inference_and_tools.py`
- `scripts/verify_ktor_device.py`
- `scripts/test_installed_builds.py`
