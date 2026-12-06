package com.agentx.admin.server

import com.agentx.admin.models.LocalModelStatus
import com.agentx.admin.models.ServerTelemetry
import com.agentx.admin.models.ServingMode
import com.agentx.core.agent.tools.mcp.McpError
import com.agentx.core.agent.tools.mcp.McpImplementation
import com.agentx.core.agent.tools.mcp.McpInitializeResult
import com.agentx.core.agent.tools.mcp.McpProtocolConstants
import com.agentx.core.agent.tools.mcp.McpRequest
import com.agentx.core.agent.tools.mcp.McpResponse
import com.agentx.core.agent.tools.mcp.McpServerCapabilities
import com.agentx.core.ota.OtaComponentRegistry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * JSON-RPC 2.0 Model Context Protocol (MCP) server handler embedded inside AgentX Serve.
 * Exposes live hub telemetry, model inventory, GPU/ASP profile, OTA catalogs, and
 * dynamically upgrades its serverVersion and tool catalog as Serve capabilities change.
 */
class ServeMcpHandler(
    private val localEngine: LocalModelServerEngine,
    private val cloudGateway: CloudGeminiGateway,
    private val thermalManager: ThermalBatteryManager? = null,
    private val otaRegistry: OtaComponentRegistry? = null,
    private val servingModeProvider: () -> ServingMode,
    private val telemetryProvider: () -> ServerTelemetry
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /** Dynamically reflects capability upgrades (loaded model, cloud gateway, OTA packs). */
    fun currentServerVersion(): String {
        val loadedTag = if (localEngine.status == LocalModelStatus.LOADED) "L1" else "L0"
        val cloudTag = if (cloudGateway.isConfigured) "C1" else "C0"
        val otaCount = otaRegistry?.listInstalled()?.size ?: 0
        return "1.5.0-$loadedTag$cloudTag-ota$otaCount"
    }

    suspend fun handleRpc(bodyText: String): Pair<Int, String> {
        val parsedObj = try {
            json.parseToJsonElement(bodyText).jsonObject
        } catch (e: Exception) {
            val err = McpResponse(
                id = "0",
                error = McpError(-32700, "Parse error: ${e.message}")
            )
            return 400 to json.encodeToString(err)
        }

        // JSON-RPC notifications (no "id" field) receive 202 Accepted
        val idElement = parsedObj["id"]
        val method = parsedObj["method"]?.jsonPrimitive?.contentOrNull ?: ""
        if (idElement == null || method.startsWith("notifications/")) {
            return 202 to "{\"status\":\"accepted\"}"
        }

        val request = try {
            json.decodeFromString(McpRequest.serializer(), bodyText)
        } catch (e: Exception) {
            val err = McpResponse(
                id = idElement.jsonPrimitive.contentOrNull ?: "0",
                error = McpError(-32600, "Invalid MCP request: ${e.message}")
            )
            return 400 to json.encodeToString(err)
        }

        val response = when (request.method) {
            "initialize" -> handleInitialize(request)
            "ping" -> McpResponse(id = request.id, result = buildJsonObject { put("pong", true) })
            "tools/list" -> handleToolsList(request)
            "tools/call" -> handleToolsCall(request)
            "resources/list" -> handleResourcesList(request)
            "resources/templates/list" -> handleResourceTemplatesList(request)
            "resources/read" -> handleResourcesRead(request)
            "prompts/list" -> handlePromptsList(request)
            "prompts/get" -> handlePromptsGet(request)
            else -> McpResponse(
                id = request.id,
                error = McpError(-32601, "Method '${request.method}' not implemented by AgentX Serve MCP")
            )
        }
        return 200 to json.encodeToString(response)
    }

    fun buildManifestJson(): String {
        val tools = buildToolDefinitionsArray()
        val obj = buildJsonObject {
            put("serverName", "AgentX-Serve-MCP")
            put("serverVersion", currentServerVersion())
            put("protocolVersion", McpProtocolConstants.LATEST_PROTOCOL_VERSION)
            put("supportedProtocols", buildJsonArray {
                McpProtocolConstants.SUPPORTED_PROTOCOL_VERSIONS.forEach { add(JsonPrimitive(it)) }
            })
            put("toolCount", tools.size)
            put("tools", tools)
        }
        return json.encodeToString(obj)
    }

    private fun handleInitialize(request: McpRequest): McpResponse {
        val requestedProto = request.params?.get("protocolVersion")?.jsonPrimitive?.contentOrNull
        val negotiatedProto = if (requestedProto in McpProtocolConstants.SUPPORTED_PROTOCOL_VERSIONS) {
            requestedProto!!
        } else {
            McpProtocolConstants.LATEST_PROTOCOL_VERSION
        }
        val result = McpInitializeResult(
            protocolVersion = negotiatedProto,
            capabilities = McpServerCapabilities(
                tools = buildJsonObject { put("listChanged", true) },
                resources = buildJsonObject { put("subscribe", false); put("listChanged", true) },
                prompts = buildJsonObject { put("listChanged", true) }
            ),
            serverInfo = McpImplementation(
                name = "AgentX-Serve-MCP",
                version = currentServerVersion()
            )
        )
        return McpResponse(id = request.id, result = json.encodeToJsonElement(McpInitializeResult.serializer(), result))
    }

    private fun handleToolsList(request: McpRequest): McpResponse {
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("tools", buildToolDefinitionsArray())
            }
        )
    }

    private fun buildToolDefinitionsArray() = buildJsonArray {
        add(toolSchemaObj(
            name = "serve_model_status",
            description = "Inspect AgentX Serve hub loaded GGUF model, inference mode, RAM footprint, and GPU OpenCL offload state."
        ))
        add(toolSchemaObj(
            name = "serve_telemetry",
            description = "Inspect live edge gateway telemetry (temperature, battery, requests served, tok/s, KV cache hit rate)."
        ))
        add(toolSchemaObj(
            name = "serve_ota_catalog",
            description = "Inspect available and installed OTA clinical/skill upgrade packages hosted on this AgentX Serve hub."
        ))
        add(toolSchemaObj(
            name = "serve_list_models",
            description = "List curated and on-disk GGUF models managed by AgentX Serve with load and quantization status.",
            propertiesBlock = buildJsonObject {
                putJsonObject("filter") {
                    put("type", "string")
                    put("description", "Optional filter: all, loaded, or downloaded")
                    put("enum", buildJsonArray {
                        add(JsonPrimitive("all"))
                        add(JsonPrimitive("loaded"))
                        add(JsonPrimitive("downloaded"))
                    })
                }
            }
        ))
        add(toolSchemaObj(
            name = "serve_run_completion",
            description = "Run a synchronous local completion on the GGUF model currently loaded in AgentX Serve.",
            propertiesBlock = buildJsonObject {
                putJsonObject("prompt") {
                    put("type", "string")
                    put("description", "Prompt text to evaluate on Serve local GGUF engine")
                }
                putJsonObject("max_tokens") {
                    put("type", "integer")
                    put("description", "Optional token budget (16..1024, default 256)")
                }
                putJsonObject("temperature") {
                    put("type", "number")
                    put("description", "Optional sampling temperature (0.0..1.5, default 0.3)")
                }
            },
            required = listOf("prompt")
        ))
        if (cloudGateway.isConfigured || servingModeProvider() != ServingMode.LOCAL_MODEL) {
            add(toolSchemaObj(
                name = "serve_cloud_route",
                description = "Check remote Gemini / cloud gateway relay readiness and active model name on AgentX Serve."
            ))
        }
    }

    private fun toolSchemaObj(
        name: String,
        description: String,
        propertiesBlock: JsonObject = buildJsonObject {},
        required: List<String> = emptyList()
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("inputSchema", buildJsonObject {
            put("type", "object")
            put("properties", propertiesBlock)
            put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
        })
    }

    private suspend fun handleToolsCall(request: McpRequest): McpResponse {
        val toolName = request.params?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
        val arguments = request.params?.get("arguments")?.let { runCatching { it.jsonObject }.getOrNull() }
        val telemetry = telemetryProvider()
        val mode = servingModeProvider()
        val thermal = thermalManager?.refresh()

        val textResult: String? = when (toolName) {
            "serve_model_status" -> buildString {
                appendLine("Server: AgentX Serve (${currentServerVersion()})")
                appendLine("Serving Mode: ${mode.label}")
                appendLine("Active GGUF: ${localEngine.activeModel.name} [${localEngine.status.name}]")
                appendLine("RAM Footprint: ${localEngine.activeModel.memoryFootprintMb} MB")
                appendLine("GPU Offload: enabled=${localEngine.gpuOffloadEnabled}, supported=${localEngine.isGpuOffloadSupported}, layers=${localEngine.gpuLayers}")
                appendLine("Available Local Models (${localEngine.allAvailableModels.size}): ${localEngine.allAvailableModels.joinToString { it.id }}")
            }.trim()

            "serve_telemetry", "serve_device_telemetry" -> buildString {
                appendLine("Requests Served: ${telemetry.requestsServed}")
                appendLine("Tokens Emitted: ${telemetry.tokensEmitted}")
                appendLine("Last Speed: ${"%.2f".format(telemetry.lastTokensPerSec)} tok/s")
                appendLine("KV Cache Hit: ${telemetry.lastKvCacheHitPct}%")
                appendLine("Thermal: ${thermal?.temperatureCelsius ?: 34.0f} C (${thermal?.status?.name ?: "OPTIMAL"})")
                appendLine("Battery: ${thermal?.batteryPct ?: 85}% (charging=${thermal?.isCharging ?: true})")
            }.trim()

            "serve_list_models" -> {
                val filter = arguments?.get("filter")?.jsonPrimitive?.contentOrNull?.lowercase() ?: "all"
                val models = localEngine.allAvailableModels.filter { model ->
                    when (filter) {
                        "loaded" -> model.isLoaded || model.id == localEngine.activeModel.id && localEngine.status == LocalModelStatus.LOADED
                        "downloaded" -> !model.filePath.isNullOrBlank()
                        else -> true
                    }
                }
                if (models.isEmpty()) {
                    "No Serve GGUF models match filter '$filter'."
                } else {
                    models.joinToString("\n") { m ->
                        val activeMark = if (m.id == localEngine.activeModel.id) "*" else "-"
                        "$activeMark ${m.id}: ${m.name} [${m.quantization}] | file=${m.filePath != null} | loaded=${m.isLoaded}"
                    }
                }
            }

            "serve_run_completion" -> {
                val prompt = arguments?.get("prompt")?.jsonPrimitive?.contentOrNull?.trim()
                if (prompt.isNullOrBlank()) {
                    "Error: 'prompt' is required for serve_run_completion."
                } else if (localEngine.status != LocalModelStatus.LOADED && localEngine.activeModel.filePath == null) {
                    "Error: No local GGUF model is loaded or staged on AgentX Serve (${localEngine.status.name})."
                } else {
                    val maxTokens = (arguments["max_tokens"]?.jsonPrimitive?.intOrNull ?: 256).coerceIn(16, 1024)
                    val temperature = (arguments["temperature"]?.jsonPrimitive?.floatOrNull ?: 0.3f).coerceIn(0f, 1.5f)
                    runCatching {
                        localEngine.generateCompletionSync(
                            prompt = prompt,
                            maxTokens = maxTokens,
                            temperature = temperature
                        ).ifBlank { "(empty completion)" }
                    }.getOrElse { err ->
                        "Error executing Serve completion: ${err.message}"
                    }
                }
            }

            "serve_ota_catalog" -> {
                val installed = otaRegistry?.listInstalled().orEmpty()
                if (installed.isEmpty()) {
                    "Built-in OTA pack available: medical-intelligence-pack (v1.1.0)"
                } else {
                    "Installed OTA components (${installed.size}): " + installed.joinToString { "${it.id}@${it.version}" }
                }
            }

            "serve_cloud_route" -> "Cloud Gateway configured=${cloudGateway.isConfigured}, activeModel=${cloudGateway.activeModelName}, mode=${mode.name}"

            else -> null
        }

        if (textResult == null) {
            return McpResponse(
                id = request.id,
                result = buildJsonObject {
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", "Unknown Serve MCP tool '$toolName'")
                        })
                    })
                    put("isError", true)
                }
            )
        }

        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", textResult)
                    })
                })
                put("isError", false)
            }
        )
    }

    private fun handleResourcesList(request: McpRequest): McpResponse {
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("resources", buildJsonArray {
                    add(buildJsonObject {
                        put("uri", "agentx://serve/status")
                        put("name", "Serve Node Status")
                        put("description", "Current AgentX Serve model and hardware telemetry summary")
                        put("mimeType", "text/plain")
                    })
                    add(buildJsonObject {
                        put("uri", "agentx://serve/models")
                        put("name", "Serve Model Catalog")
                        put("description", "Discovered and curated GGUF models available on AgentX Serve")
                        put("mimeType", "application/json")
                    })
                    add(buildJsonObject {
                        put("uri", "agentx://serve/metrics")
                        put("name", "Serve Live Metrics")
                        put("description", "Gateway throughput, KV cache hit rate, thermal status, and battery telemetry")
                        put("mimeType", "application/json")
                    })
                })
            }
        )
    }

    private fun handleResourceTemplatesList(request: McpRequest): McpResponse {
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("resourceTemplates", buildJsonArray {
                    add(buildJsonObject {
                        put("uriTemplate", "agentx://serve/models/{id}")
                        put("name", "Serve Model Spec")
                        put("description", "Inspect metadata for a specific GGUF model id")
                        put("mimeType", "application/json")
                    })
                })
            }
        )
    }

    private fun handleResourcesRead(request: McpRequest): McpResponse {
        val uri = request.params?.get("uri")?.jsonPrimitive?.contentOrNull ?: "agentx://serve/status"
        val telemetry = telemetryProvider()
        val thermal = thermalManager?.refresh()
        val (mimeType, content) = when {
            uri == "agentx://serve/models" -> "application/json" to json.encodeToString(
                buildJsonObject {
                    put("activeModelId", localEngine.activeModel.id)
                    put("status", localEngine.status.name)
                    put("models", buildJsonArray {
                        localEngine.allAvailableModels.forEach { m ->
                            add(buildJsonObject {
                                put("id", m.id)
                                put("name", m.name)
                                put("quantization", m.quantization)
                                put("isLoaded", m.isLoaded)
                                put("hasFile", !m.filePath.isNullOrBlank())
                            })
                        }
                    })
                }
            )
            uri == "agentx://serve/metrics" -> "application/json" to json.encodeToString(
                buildJsonObject {
                    put("requestsServed", telemetry.requestsServed)
                    put("tokensEmitted", telemetry.tokensEmitted)
                    put("lastTokensPerSec", telemetry.lastTokensPerSec)
                    put("lastKvCacheHitPct", telemetry.lastKvCacheHitPct)
                    put("thermalCelsius", thermal?.temperatureCelsius ?: 34.0f)
                    put("batteryPct", thermal?.batteryPct ?: 85)
                }
            )
            uri.startsWith("agentx://serve/models/") -> {
                val modelId = uri.removePrefix("agentx://serve/models/")
                val match = localEngine.allAvailableModels.firstOrNull { it.id == modelId }
                if (match == null) {
                    return McpResponse(
                        id = request.id,
                        error = McpError(-32602, "Unknown Serve model resource: $uri")
                    )
                }
                "application/json" to json.encodeToString(
                    buildJsonObject {
                        put("id", match.id)
                        put("name", match.name)
                        put("quantization", match.quantization)
                        put("memoryFootprintMb", match.memoryFootprintMb)
                        put("isLoaded", match.isLoaded)
                        put("hasFile", !match.filePath.isNullOrBlank())
                    }
                )
            }
            else -> "text/plain" to "Serve v${currentServerVersion()} | mode=${servingModeProvider().name} | model=${localEngine.activeModel.name} (${localEngine.status.name}) | reqs=${telemetry.requestsServed}"
        }
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("uri", uri)
                        put("mimeType", mimeType)
                        put("text", content)
                    })
                })
            }
        )
    }

    private fun handlePromptsList(request: McpRequest): McpResponse {
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("prompts", buildJsonArray {
                    add(buildJsonObject {
                        put("name", "serve_device_audit")
                        put("description", "Audit Edge Gateway model health, memory headroom, and GPU acceleration readiness.")
                        put("arguments", buildJsonArray {})
                    })
                    add(buildJsonObject {
                        put("name", "serve_model_routing_advice")
                        put("description", "Recommend optimal local GGUF vs cloud relay routing given current thermal/KV state.")
                        put("arguments", buildJsonArray {
                            add(buildJsonObject {
                                put("name", "workload")
                                put("description", "Workload profile (e.g. clinical, code, summarization)")
                                put("required", false)
                            })
                        })
                    })
                })
            }
        )
    }

    private fun handlePromptsGet(request: McpRequest): McpResponse {
        val name = request.params?.get("name")?.jsonPrimitive?.contentOrNull ?: "serve_device_audit"
        val args = request.params?.get("arguments")?.let { runCatching { it.jsonObject }.getOrNull() }
        val promptText = when (name) {
            "serve_model_routing_advice" -> {
                val workload = args?.get("workload")?.jsonPrimitive?.contentOrNull?.ifBlank { "general" } ?: "general"
                "Evaluate Serve routing for '$workload' workload: compare serve_model_status (${localEngine.activeModel.name}), serve_telemetry, and serve_cloud_route headroom."
            }
            else -> "Inspect serve_model_status and serve_telemetry, then report GPU/RAM headroom and latency health."
        }
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("description", "Edge Gateway diagnostic prompt ($name)")
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonObject {
                            put("type", "text")
                            put("text", promptText)
                        })
                    })
                })
            }
        )
    }
}
