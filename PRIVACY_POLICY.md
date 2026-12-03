# Privacy Policy — AgentX Suite

**Effective Date:** November 27, 2026  
**Version:** 1.1.1  
**Repository:** [https://github.com/Sharmapank-j/agentX-suite](https://github.com/Sharmapank-j/agentX-suite)  
**Maintained by:** Pankaj Sharma ([ps2180809@gmail.com](mailto:ps2180809@gmail.com))

---

## 1. Executive Summary & Core Privacy Philosophy

The **AgentX Suite**—encompassing **AgentX** (`com.agentx`), **AgentX Medical** (`com.agentx.medical`), **AgentX Serve** (`com.agentx.admin`), and the **AgentX Core Library** (`com.agentx:core`)—is architected on the principles of **Data Sovereignty, Zero Telemetry, and Local-First Edge Intelligence**.

* **We do not collect, monitor, store, or sell your personal data.**
* **We do not track your prompts, chat histories, or model outputs.**
* **We do not embed third-party analytics, crash-telemetry, or advertising SDKs.**
* **All primary artificial intelligence inference executes locally on your device hardware.**

---

## 2. Information We Do NOT Collect (Zero-Telemetry Commitment)

The AgentX Suite contains **zero telemetry libraries** (confirmed in `gradle/libs.versions.toml` and module Gradle dependencies). Specifically, we never harvest or transmit:

1. **User Communications & Prompts:** Text queries, conversational context, attached prompt images, model completions, and agent reasoning chains remain locally on your device unless you explicitly enable cloud inference or remote serving.
2. **Clinical & Health Information:** Medical scenarios, calculations, drug-safety checks, and lab interpretations evaluated within AgentX Medical execute locally. No health data is collected by or accessible to the developers.
3. **Images & Files:** Photos selected from the system media picker for local multimodal vision inference (`mmproj-*.gguf`) are decoded in memory locally (or sent directly to Google Gemini only if you explicitly configure and invoke cloud mode).
4. **Persistent Device Identifiers & Location:** We do not collect IMEI, Android Advertising ID, GPS coordinates, or location telemetry.
5. **Third-Party SDKs:** We do not include Firebase Analytics, Crashlytics, Mixpanel, Meta SDK, AppsFlyer, or ad networks.

---

## 3. Data Processed Locally on Your Device

1. **Local Native Inference (`llama.cpp`):** `.gguf` language models and `mmproj-*.gguf` vision projectors run locally via `libagentx_llama.so`. Generation runs with a 10-minute partial wake-lock safeguard inside `LlamaCppEngine`.
2. **Local SQLite Databases (Room):** Conversations, messages, custom agents, and server traffic/key tables are persisted locally in `agentx_database.db`, `agentx_medical_database.db`, and `agentx_admin_database.db` inside Android's private app storage. *(Note: `android:allowBackup="true"` is currently set in app manifests; see [SECURITY.md](SECURITY.md) for backup considerations.)*
3. **Hardware-Backed Credential Storage (`SecureCredentialStore`):** API tokens and gateway credentials stored in preferences are encrypted with **AES-256-GCM** using keys isolated in the **Android Keystore System** (`enc:v1:` prefix), with legacy plaintext read compatibility.
4. **Local Vector & Long-Term Memory:** `RagEngine` and `LongTermMemory` operate strictly in-process/on-device with user deletion controls.

---

## 4. Optional Network-Dependent Features

AgentX and AgentX Medical function in full Airplane Mode. Network traffic occurs **only** when you explicitly invoke one of the following features:

1. **User-Configured Cloud Inference (Google Gemini):** If you supply your own Gemini API key and invoke cloud mode, prompts and any selected image are sent over HTTPS directly from your device to `generativelanguage.googleapis.com` under [Google's Privacy Policy](https://policies.google.com/privacy).
2. **AgentX Serve — LAN & Public Tunneling:**
   * **LAN HTTP Server:** When started, `AgentXServerService` runs Ktor CIO on port `8080` (`0.0.0.0` by default when LAN is enabled) with NSD service advertisement (`_agentx-serve._tcp`). HTTP on the LAN is unencrypted; traffic logs (`clientIp`, `method`, `path`, `statusCode`, `latencyMs`, `tokensEmitted`) are stored locally in `agentx_admin.db`.
   * **Pinggy SSH Reverse Tunnel:** When tunneling is active, `TunnelManager` opens an outbound SSH session (`free.pinggy.io` / `a.pinggy.io` port `443` or `22`) using an ephemeral in-memory 2048-bit RSA keypair to expose a temporary `https://` endpoint. All non-health protected endpoints require a Bearer API key, and the static dev key is rejected for public WAN IPs.
   * **Cloud Rendezvous & Experimental UDP P2P (`PairingManager` / `P2PDataChannel`):** Pairing publishes an ephemeral 6-digit code JSON payload (endpoints, active model, UDP candidate, and active server API key) to `kvdb.io` and queries `stun.l.google.com:19302` / `stun.cloudflare.com:3478` via STUN. **Notice:** `P2PDataChannel` uses raw UDP packets without DTLS-SRTP encryption; disable P2P or use the Pinggy HTTPS tunnel when sending sensitive prompts across untrusted networks.
3. **Hugging Face GGUF Downloads & OTA Component Updates:** User-initiated model downloads fetch `.gguf` files from user-selected URLs; OTA updates fetch component manifests from your configured AgentX Serve hub or custom URL and verify SHA-256 checksums before atomic installation.

---

## 5. Manifest-Verified Android Permissions

The table below reflects the **exact permissions declared in the application `AndroidManifest.xml` files** (`app`, `medical`, `admin`, `core`):

| Permission | Declared In | Technical Purpose | Privacy Safeguard |
| :--- | :--- | :--- | :--- |
| `INTERNET` | `:app`, `:medical`, `:admin` | Optional cloud Gemini API calls, model/OTA downloads, LAN Ktor server, Pinggy SSH tunnel, STUN/Rendezvous pairing. | Never used for background telemetry or ad reporting. |
| `ACCESS_NETWORK_STATE` | `:app`, `:medical`, `:admin` | Monitors Wi-Fi vs. cellular connectivity for gateway health checks and download handling. | Evaluated in-memory only; never transmitted externally. |
| `ACCESS_WIFI_STATE` | `:app`, `:admin` | Supports local Wi-Fi network state checks and LAN NSD discovery/serving. | Local network inspection only; no location scanning. |
| `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`) | `:app`, `:medical`, `:admin` | Reads user `.gguf` weights on Android 8–12 devices. | Only triggered when browsing/scanning for local model files. |
| `MANAGE_EXTERNAL_STORAGE` | `:app`, `:medical`, `:admin` | Allows broad POSIX file scanning and reading of large `.gguf` / `mmproj` weights in `/sdcard/Download` and `/sdcard/Documents` for `llama.cpp` `fopen`/`mmap`. | Code strictly filters for `.gguf` files; never harvests or uploads personal documents. |
| `FOREGROUND_SERVICE` | `:app`, `:medical`, `:admin` | Permits foreground service execution infrastructure. | Used actively by AgentX Serve (`AgentXServerService`) with a persistent user notification. |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | `:admin` | Required on Android 14+ to run `AgentXServerService` as a `connectedDevice` foreground service. | Active only while the user keeps Serve running; stopped cleanly via UI/notification stop action. |
| `POST_NOTIFICATIONS` | `:app`, `:medical`, `:admin` | Displays foreground service status (`AgentX Serve — ONLINE`) and completion alerts on Android 13+. | Zero promotional notifications. |
| `WAKE_LOCK` | `:app`, `:medical`, `:admin` | Prevents CPU sleep during inference (10-minute safeguard in `LlamaCppEngine`) and active server hosting (up to 12-hour max acquisition while `AgentXServerService` is running). | Released immediately upon completion, stop, or service shutdown. |
| `VIBRATE` | `:app`, `:medical`, `:core` | Tactile haptic feedback controlled by `HapticFeedbackHelper`. | Local hardware actuator only. |

*(Note: No `CAMERA` or `ACCESS_FINE_LOCATION` permissions are requested or declared by any module in the AgentX Suite.)*

---

## 6. Healthcare & HIPAA Considerations

**AgentX Medical is an educational and clinical decision-support tool. It is not a cleared medical device under FDA (21 CFR Part 820 / SaMD) or EU MDR regulations.** See [DISCLAIMER.md](DISCLAIMER.md).

Because AgentX Medical does not collect, store on remote developer servers, or transmit Protected Health Information (PHI) during offline execution, the developers do not act as a Business Associate or Covered Entity under HIPAA/HITECH. Practitioners remain responsible for local device custody, screen lock hygiene, and compliance when choosing external/cloud providers or enabling device backups.

---

## 7. Data Deletion & User Control

* **In-App Controls:** Delete individual conversations, clear episodic/profile memories, revoke Serve API keys, or remove staged `.gguf` models inside each application.
* **System Uninstall:** Uninstalling the app deletes its private Room databases, `SharedPreferences`, staged app-sandbox model files, and Android Keystore aliases.

---

## 8. License & Contact

Open-source under the **Apache 2.0 License** ([LICENSE](LICENSE); `llama.cpp` under MIT [NOTICE](NOTICE)).  
Contact: Pankaj Sharma ([ps2180809@gmail.com](mailto:ps2180809@gmail.com)) • [GitHub Issues](https://github.com/Sharmapank-j/agentX-suite/issues).
