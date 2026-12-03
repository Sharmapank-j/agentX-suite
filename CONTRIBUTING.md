# Contributing to AgentX Suite

We welcome contributions to the **AgentX Suite** (`:core`, `:app`, `:medical`, and `:admin`)! Whether you are fixing bugs, adding deterministic clinical tools, hardening local `llama.cpp` inference, or improving Jetpack Compose UI, your contributions are appreciated.

---

## Architecture & Evidence-Based Principles

1. **Local-First & Privacy Preserving**:
   - Prioritize offline on-device computation via GGUF and `llama_jni.cpp` (`LlamaCppNativeBridge`).
   - Never log, leak, or transmit user data, API keys, or patient clinical information without explicit user consent.
2. **Defensive Stability & Null Safety**:
   - Native C++ JNI code must validate pointers/handles, check JNI exceptions, and honor atomic cancellation flags cleanly.
   - Coroutine cancellations must never crash the ART VM.
3. **Deterministic & Evidence-Based Clinical Tooling**:
   - Never rely on LLMs for arithmetic or clinical risk scoring. Route medical calculations through deterministic Kotlin tools in `com.agentx.medical.core.agent.tools.ClinicalToolExecutor` with peer-reviewed literature references and explicit disclaimers.
4. **Honest Reporting & Clean Multi-Agent Boundaries**:
   - Maintain clear separation between Planning, Execution, and Aggregation (`Orchestrator.kt` / `AgentFramework.kt`).
   - Never mark a feature or benchmark complete in documentation without verified source/test/device evidence.

---

## Development Setup

1. **Prerequisites**:
   - Android Studio Ladybug / Meerkat (or newer)
   - JDK 21 (Eclipse Temurin / OpenJDK recommended)
   - Android SDK 35 (`compileSdk = 35`, `minSdk = 26`)
   - Android NDK `27.0.12077973` and CMake `3.22.1`

2. **Clone & Build**:
   ```bash
   git clone https://github.com/Sharmapank-j/agentX-suite.git
   cd agentX-suite
   ./gradlew assembleRelease
   ```

3. **Run Full Unit Test Suite**:
   ```bash
   ./gradlew testDebugUnitTest
   ```
   *All 207 unit tests across all 45 test suites (`:core`, `:app`, `:medical`, `:admin`) must pass before submitting a pull request.*

---

## Pull Request Guidelines

1. Fork the repository and create a feature branch (`git checkout -b feature/your-change`).
2. Adhere to Kotlin Official Style Guide and Material 3 Jetpack Compose best practices.
3. Ensure safe native resource cleanup (`nativeFree`, wake-lock release, no memory leaks).
4. Add or update unit tests for any new tools, calculators, providers, security rules, or ViewModels.
5. Keep documentation synchronized with actual verified code behavior and test results.
