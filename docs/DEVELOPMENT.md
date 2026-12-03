# AgentX Development Guide (v1.1.1)

## Prerequisites
- Android Studio Ladybug / Meerkat or newer
- Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`, Build Tools `34.0.0`+)
- JDK 21 (Eclipse Temurin / OpenJDK)
- Android NDK `27.0.12077973` and CMake `3.22.1`

## Project Setup
1. Clone the repository:
   ```bash
   git clone https://github.com/Sharmapank-j/agentX-suite.git
   cd agentX-suite
   ```
2. Ensure `local.properties` points to your local Android SDK installation:
   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```
   *(On Windows, escape backslashes, e.g. `sdk.dir=C\:\\Users\\<User>\\AppData\\Local\\Android\\Sdk`.)*
3. Ensure `JAVA_HOME` points to JDK 21.
4. Build and test using Gradle:
   ```bash
   # Run all unit tests across :core, :app, :medical, :admin
   ./gradlew testDebugUnitTest

   # Build non-debuggable release APKs
   ./gradlew :app:assembleRelease :medical:assembleRelease :admin:assembleRelease
   ```

## Native `llama.cpp` Build Details
- `:core/src/main/cpp/CMakeLists.txt` pins upstream `ggml-org/llama.cpp` (`d38bea34227bbf9069d62fdc239c98ab6e05435a`) via CMake `FetchContent` with `LLAMA_BUILD_MTMD ON` and `-O3 -DNDEBUG`.
- Target ABIs configured in `core/build.gradle.kts`: `arm64-v8a`, `x86_64`.
- `core/build.gradle.kts` automatically reuses a locally cached `.cxx/Debug/.../_deps/llama_cpp-src` directory if present, avoiding redundant network clones during local release builds.

## Key Modules
- `:core` — `LlamaCppNativeBridge`, `GgufMetadataParser`, `SecureCredentialStore`, `HardwareProfiler`, `RagEngine`, `LongTermMemory`, `HttpMcpClient`, `OtaUpdateManager`, STUN/UDP P2P.
- `:app` — Consumer flagship assistant (`com.agentx`).
- `:medical` — Clinical decision-support & educational assistant (`com.agentx.medical`).
- `:admin` — Edge HTTP/SSE server, Pinggy SSH tunnel, and Room auth console (`com.agentx.admin`).
