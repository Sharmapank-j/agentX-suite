# AgentX Suite — Local GGUF Model & Vision Projector Guide (v1.1.1)

**Engine:** Upstream `ggml-org/llama.cpp` (pinned commit `d38bea34227bbf9069d62fdc239c98ab6e05435a` with `mtmd` enabled)  
**Execution Mode:** On-Device C++ NDK (`27.0.12077973`) + JNI (`libagentx_llama.so`), CPU-first (`LLAMA_LOAD_MODE_MMAP`)  
**Modules:** AgentX (`:app`), AgentX Medical (`:medical`), AgentX Serve (`:admin`)

---

## 1. Compatible Model Formats & Memory Sizing

`libagentx_llama.so` runs quantized `.gguf` models supported by the pinned `llama.cpp` revision. Choose parameter sizes compatible with your device's available free RAM:

| Example Family | Size | Recommended Quantization | Approx. File Size | Target Device RAM |
| :--- | :--- | :--- | :--- | :--- |
| **SmolLM2** | 360M / 1.7B | `Q4_K_M` | ~0.27 – 1.1 GB | 4 GB+ RAM phones |
| **DeepSeek-R1-Distill** | 1.5B | `Q4_K_M` | ~1.1 GB | 6 GB+ RAM phones |
| **Llama 3.2** | 1B / 3B | `Q4_K_M` | ~0.7 – 2.0 GB | 6 GB+ RAM phones |
| **Qwen 2.5** | 1.5B / 3B | `Q4_K_M` | ~1.1 – 2.1 GB | 6 GB+ RAM phones |
| **Medimind-v2** *(verified)* | ~1.5B–2B class | `Q5_K_M` | ~1.05 GB | Tested on 6 GB/8 GB Android 13 |
| **Moondream2 / MiniCPM-V** | 1.5B – 3B | `Q4_K_M` + `mmproj` | ~1.8 – 3.0 GB | 6 GB–8 GB+ RAM (multimodal vision) |

---

## 2. Multimodal Local Vision Setup (`mmproj`)

In `:app` and `:admin`, `LlamaCppEngine` / `LocalModelServerEngine` supports local multimodal vision via `mtmd` (`nativeLoadVisionProjector`, `nativeGenerateMultimodal`):

1. Place your `.gguf` model weights and matching `mmproj-*.gguf` projector file in the same directory (`/sdcard/Download/`, `/sdcard/Documents/`, or app-staged `models/`).
2. During load, the engine auto-detects any sibling `.gguf` file containing `"mmproj"` in its filename (or uses an explicitly configured `mmprojPath`).
3. When `supportsVision == true`, image payloads (`imageBase64`) are processed locally through `nativeGenerateMultimodal`. *(AgentX Medical's `LlamaCppEngine` currently focuses on text-only clinical consultations.)*

---

## 3. Safe Loading, Threading & Resource Management

- **Mutex-Guarded Lifecycle:** `loadModel` and `unloadModel` run under a coroutine `Mutex`, cancelling active generation and freeing `llama_context`, `llama_model`, and `mtmd_context` handles before allocating new weights.
- **CPU Thread Control:** AgentX Serve (`LocalModelServerEngine`) defaults to `max(1, availableProcessors - 1)` threads and exposes a live processor thread selector; `:app` clamps to `1..min(8, cores)` and `:medical` clamps to `1..4` threads.
- **Canonical Staging Paths (`ModelFileManager`):** Imported SAF files sanitize both `modelId` and `fileName` (`[^a-zA-Z0-9._-]`) and enforce canonical sandbox prefix checks before staging or deletion.
- **Hardware Telemetry (`HardwareProfiler`):** Reads `/proc/meminfo` (`MemTotal`, `MemAvailable`), `/proc/self/statm` RSS, and `BatteryManager.EXTRA_TEMPERATURE` (throttling flagged at `>= 42.0°C`).
