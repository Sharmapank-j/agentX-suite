# AgentX Serve App Assets

**Package:** `com.agentx.admin` *(debug: `com.agentx.admin.debug`)*  
**Module:** `:admin`  
**Role:** Android-hosted OpenAI-compatible inference server and gateway.

This directory contains branding assets for AgentX Serve.

**Version Status (v1.1.1):** Current `v1.1.1` release builds (`AgentX-Serve-v1.1.1.apk`) run an embedded Ktor CIO HTTP/SSE server (port `8080`) backed by `:core`'s native `llama.cpp` runtime (`libagentx_llama.so`), Zero-Trust Bearer auth (`ClientManager`), dynamic CPU thread allocation, thermal throttling, Pinggy SSH reverse tunneling (`TunnelManager`), and an OTA distribution hub. Curated catalog entries remain discovery metadata until a local `.gguf` file is selected and loaded.

## Branding Assets
- `ic_launcher_foreground.xml` — Server stack / Neural-X foreground vector.
- `ic_launcher_background.xml` — Carbon dark background vector.
