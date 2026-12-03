# AgentX Suite — Security Architecture & Verified Posture (v1.1.1)

**Classification:** Evidence-Based Security Audit & Architecture Specification  
**Version:** 1.1.1  
**Audit Date:** November 27, 2026  
**Modules Audited:** `:core`, `:app`, `:admin`, `:medical`

---

## 1. Security Architecture Principles

1. **Zero-Trust Edge Serving Default**: `ClientManager` enforces authentication by default (`isAuthEnforced = true`). Requests to protected routes (`/v1/models/load`, `/v1/models/unload`, `/v1/chat/completions`, `/ota/publish`) require a valid Bearer / `X-API-Key` header.
2. **IP-Aware Developer Key Restriction**: The fallback developer key (`ax-master-serve-key`) is restricted in `ClientManager.isKeyValid()` to loopback (`127.0.0.1`, `::1`, `localhost`) and RFC-1918 private subnets (`10.x`, `172.16–31.x`, `192.168.x`), rejecting public WAN requests via `X-Forwarded-For`.
3. **Hardware-Backed Credential Storage (`SecureCredentialStore`)**: Cloud API keys and pairing secrets are encrypted on Android via **AES-256-GCM** using keys inside the hardware **Android Keystore** (`enc:v1:` prefix), with transparent migration for legacy plaintext entries. *(Note: During host JVM unit tests where `AndroidKeyStore` does not exist, a fallback AES-128 in-memory test cipher is used.)*
4. **Canonical Path Traversal Guard (`ModelFileManager` & `OtaVerifier`)**: Model staging sanitizes both `modelId` and `fileName` via `[^a-zA-Z0-9._-]`, verifies destination canonical paths stay inside `modelsDir.canonicalPath + File.separator`, and deletes staged files with `file.delete()`. OTA packages validate SHA-256 checksums and reject `..` / path separators in `OtaVerifier`.
5. **Local-First Medical Isolation**: Offline mode executes inference and all 14 deterministic calculators locally with zero external network calls (`HipaaOfflineInvariantsTest.kt`).

---

## 2. Verified Controls & Residual Risks Matrix

| Area | Implemented Control (Verified in Code) | Residual Risk / Honest Limitation | Verification Evidence |
| :--- | :--- | :--- | :--- |
| **Credential Storage** | AES-256-GCM via Android Keystore (`SecureCredentialStore.kt`) with 12-byte random IV & 128-bit GCM tag. | `android:allowBackup="true"` is enabled in app manifests; cloud backup exclusion rules should be tightened in future hardening. | `SecureCredentialStoreTest.kt` (3 tests) |
| **Service Boundaries** | `AgentXServerService` declares `android:exported="false"` in `admin/src/main/AndroidManifest.xml`. | None for external IPC service invocation. | `admin/src/main/AndroidManifest.xml` |
| **Path Traversal (LFI)** | `ModelFileManager` (`:app` & `:medical`) sanitizes `modelId` + `fileName` and enforces `canonicalPath.startsWith(modelsDir + File.separator)` before write/delete. | `deleteStagedFile` uses standard `file.delete()` (does not securely zero-overwrite multi-GB files before unlinking). | Code audit + `OtaComponentSystemTest.kt` |
| **Serve Auth & Endpoints** | `/v1/chat/completions`, `/v1/models/load`, `/v1/models/unload`, `/ota/publish` enforce `ClientManager.isKeyValid()`. | `/health`, `/v1/models`, `/asp/v1/profile`, `/ota/manifest`, `/ota/download/{id}`, and `/api/v1/clinical/consult` are intentionally readable without auth for discovery/OTA; `/v1/embeddings` and `/v1/agents/execute` fail closed with HTTP `501`. | `KtorAgentXServer.kt`, `AgentXServerServingTest.kt` (4 tests) |
| **Transport Encryption (LAN & WAN)** | **WAN:** `TunnelManager` opens an outbound SSH reverse tunnel via JSch (`port 443`/`22`) to Pinggy exposing an HTTPS URL.<br>**LAN:** Ktor CIO serves HTTP on `:8080`. | **1.** `LocalTlsManager` generates an RSA-2048 fingerprint and `SSLContext` helper, but Ktor CIO does **not** currently mount an active port `8443` HTTPS listener.<br>**2.** `TunnelManager` sets `StrictHostKeyChecking = "no"` for ephemeral SSH connections.<br>**3.** `android:usesCleartextTraffic="true"` is enabled for LAN `http://` client testing. | `KtorAgentXServer.kt`, `LocalTlsManager.kt`, `TunnelManager.kt` |
| **Experimental UDP P2P (`P2PDataChannel`)** | `StunClient` resolves reflexive IP/port; `RendezvousService` exchanges 6-digit pairing tickets via `kvdb.io`. | `P2PDataChannel` sends **unencrypted raw UDP JSON packets** (`MAGIC_BYTE = 0x58`) without DTLS-SRTP or per-packet authentication tokens. Use Pinggy HTTPS for encrypted remote traffic. | `P2PDataChannel.kt`, `PairingManager.kt` |
| **Storage Permissions** | `MANAGE_EXTERNAL_STORAGE` + `READ_EXTERNAL_STORAGE` (<=API 32) declared to access `/sdcard/Download/*.gguf`. | Broad POSIX permission needed by `llama.cpp` native `fopen`; Play Store release would require SAF-only refactoring (`stageModelFile` copy). | App `AndroidManifest.xml` files |
| **Clinical Guardrails** | 14 deterministic Kotlin calculators with peer-reviewed citations + non-exhaustive `DrugSafetyChecker` disclaimer + EBM anti-fabrication system prompt rules. | LLM narrative outputs remain probabilistic and must never replace licensed clinical judgment. | `ClinicalCalculatorsTest.kt` (16 tests), `MedicalIntelligenceEngineTest.kt` (15 tests) |

---

## 3. Cryptographic & Auth Implementation Summary

```kotlin
// SecureCredentialStore.kt (Android Keystore AES-256-GCM)
val spec = KeyGenParameterSpec.Builder(
    "agentx_credential_master_key",
    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
)
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
    .setKeySize(256)
    .build()
```

- **Auth & Traffic Auditing**: Validated requests to `/v1/chat/completions` record client IP, HTTP status, latency, and token totals into Room (`agentx_admin_database.db`).
- **Thermal Backpressure**: `LocalModelServerEngine` reads device battery temperature via `ThermalBatteryManager`; `HardwareProfiler` flags throttling at `>= 42.0°C`.

---

## 4. Reporting Vulnerabilities

Please report suspected security vulnerabilities privately to **ps2180809@gmail.com** or open a GitHub issue for non-sensitive hardening improvements at [github.com/Sharmapank-j/agentX-suite/issues](https://github.com/Sharmapank-j/agentX-suite/issues).
