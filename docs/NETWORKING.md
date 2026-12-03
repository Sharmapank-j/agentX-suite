# AgentX Serve — Cross-Network & Tunneling Guide (v1.1.1)

**Verified Transport Stack:** Embedded Ktor CIO HTTP/SSE + Pinggy SSH Reverse Tunnel + Android NSD + Experimental UDP P2P  
**Target Applications:** AgentX (`:app`), AgentX Medical (`:medical`), AgentX Serve (`:admin`)

---

## 1. Network Topology Overview

AgentX Serve (`com.agentx.admin`) provides three connectivity mechanisms depending on network topology:

```text
+-------------------------------------------------------------------------+
|                        LAYER 1: LAN HTTP / SSE                          |
|   Ktor CIO bound to 0.0.0.0:8080 (when enableLan=true) or 127.0.0.1     |
|   Discovery: Android NsdManager ("_agentx-serve._tcp")                  |
+-------------------------------------------------------------------------+
                                    │
                                    ▼
+-------------------------------------------------------------------------+
|                 LAYER 2: IN-APP SSH REVERSE TUNNEL (HTTPS)              |
|   Outbound JSch SSH session to free.pinggy.io / a.pinggy.io (443 / 22) |
|   Exposes a public https://*.pinggy... URL across CGNAT without ports.  |
+-------------------------------------------------------------------------+
                                    │
                                    ▼
+-------------------------------------------------------------------------+
|           LAYER 3: CLOUD RENDEZVOUS + EXPERIMENTAL UDP P2P              |
|   STUN NAT discovery (stun.l.google.com:19302) + kvdb.io 6-digit ticket |
|   Direct raw UDP packet streaming (P2PDataChannel, unencrypted JSON).   |
+-------------------------------------------------------------------------+
```

---

## 2. In-App Reverse Tunneling (`TunnelManager.kt`)

When serving across cellular networks or external Wi-Fi:
1. When AgentX Serve starts, `AgentXServerService` triggers `TunnelManager.startTunnel(localPort = 8080)`.
2. `TunnelManager` generates an ephemeral in-memory 2048-bit RSA SSH identity and connects to `free.pinggy.io` or `a.pinggy.io` (preferring port `443` SSL failover, then port `22`).
3. A background IO coroutine continuously drains the SSH shell channel window while sending keep-alives every 5 seconds.
4. Once Pinggy prints the assigned `https://...` URL, it is published in `ServerTelemetry` and embedded in the pairing payload.
5. **Note on Provider Options:** Selecting `CUSTOM_RELAY` uses a user-supplied `http://` or `https://` URL directly; `CLOUDFLARE` and `NGROK` enum selections currently fall back to the embedded Pinggy SSH broker because standalone `cloudflared`/`ngrok` binaries are not bundled in the APK.

---

## 3. 6-Digit Cloud Rendezvous & Experimental UDP P2P (`PairingManager.kt`)

1. **Host Publication:** `PairingManager` generates a 6-digit code (`100000`–`999999`), resolves a reflexive UDP candidate via `StunClient`, generates a 512×512 QR bitmap, and publishes a `PairingPayload` (LAN URL, WAN tunnel URL, active API key, active model, UDP candidate) to `RendezvousService` (`kvdb.io`).
2. **Client Discovery:** AgentX or AgentX Medical resolves the 6-digit code or QR payload in `SettingsViewModel` to populate gateway URL, API key, and optional UDP ticket.
3. **Security Limitation of UDP P2P:** `P2PDataChannel` is an experimental raw UDP JSON protocol (`MAGIC_BYTE = 0x58`) **without DTLS-SRTP encryption or per-packet bearer checks**. For encrypted WAN inference over untrusted networks, use the Pinggy `https://` reverse tunnel URL with Bearer authentication rather than direct UDP.

---

## 4. Zero-Trust Access Control & Local TLS Status

- **Protected Routes (`ClientManager.isKeyValid`):** `/v1/chat/completions`, `/v1/models/load`, `/v1/models/unload`, and `/ota/publish` require a valid Bearer or `X-API-Key` token when `isAuthEnforced = true` (default).
- **Public-WAN Key Guard:** Requests carrying the static developer key `ax-master-serve-key` are accepted **only** for loopback/RFC-1918 private IPs (`127.0.0.1`, `10.x`, `172.16–31.x`, `192.168.x`) and rejected on public WAN `X-Forwarded-For` origins.
- **Thermal Backpressure:** Thermal telemetry is tracked via `ThermalBatteryManager` (`HardwareProfiler` flags throttling at `>= 42.0°C`).
- **Local TLS Note:** `LocalTlsManager` generates a local RSA-2048 SHA-256 fingerprint for display, while `KtorAgentXServer` currently binds an HTTP CIO listener on port `8080` (no active port `8443` TLS listener is mounted).
