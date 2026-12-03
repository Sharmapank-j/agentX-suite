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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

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

    fun handleRpc(bodyText: String): Pair<Int, String> {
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
        if (cloudGateway.isConfigured || servingModeProvider() != ServingMode.LOCAL_MODEL) {
            add(toolSchemaObj(
                name = "serve_cloud_route",
                description = "Check remote Gemini / cloud gateway relay readiness and active model name on AgentX Serve."
            ))
        }
    }

    private fun toolSchemaObj(name: String, description: String): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("inputSchema", buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {})
            put("required", buildJsonArray {})
        })
    }

    private fun handleToolsCall(request: McpRequest): McpResponse {
        val toolName = request.params?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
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

            "serve_telemetry" -> buildString {
                appendLine("Requests Served: ${telemetry.requestsServed}")
                appendLine("Tokens Emitted: ${telemetry.tokensEmitted}")
                appendLine("Last Speed: ${"%.2f".format(telemetry.lastTokensPerSec)} tok/s")
                appendLine("KV Cache Hit: ${telemetry.lastKvCacheHitPct}%")
                appendLine("Thermal: ${thermal?.temperatureCelsius ?: 34.0f} C (${thermal?.status?.name ?: "OPTIMAL"})")
                appendLine("Battery: ${thermal?.batteryPct ?: 85}% (charging=${thermal?.isCharging ?: true})")
            }.trim()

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
                })
            }
        )
    }

    private fun handleResourcesRead(request: McpRequest): McpResponse {
        val uri = request.params?.get("uri")?.jsonPrimitive?.contentOrNull ?: "agentx://serve/status"
        val telemetry = telemetryProvider()
        val content = "Serve v${currentServerVersion()} | mode=${servingModeProvider().name} | model=${localEngine.activeModel.name} (${localEngine.status.name}) | reqs=${telemetry.requestsServed}"
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("uri", uri)
                        put("mimeType", "text/plain")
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
                })
            }
        )
    }

    private fun handlePromptsGet(request: McpRequest): McpResponse {
        val name = request.params?.get("name")?.jsonPrimitive?.contentOrNull ?: "serve_device_audit"
        return McpResponse(
            id = request.id,
            result = buildJsonObject {
                put("description", "Edge Gateway diagnostic prompt ($name)")
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonObject {
                            put("type", "text")
                            put("text", "Inspect serve_model_status and serve_telemetry, then report GPU/RAM headroom and latency health.")
                        })
                    })
                })
            }
        )
    }
}
