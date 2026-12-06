package com.agentx.core.agent.tools.mcp

import com.agentx.core.agent.tools.McpClient
import com.agentx.core.agent.tools.ToolDefinition
import com.agentx.core.agent.tools.ToolExecutionResult
import com.agentx.core.agent.tools.ToolParameter
import com.agentx.core.agent.tools.ToolPermissionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Standard HTTP/JSON-RPC 2.0 client for remote Model Context Protocol (MCP) servers.
 */
class HttpMcpClient(
    override val serverName: String,
    val endpointUrl: String,
    val authToken: String? = null,
    private val connectTimeoutMs: Int = 8000,
    private val readTimeoutMs: Int = 30000
) : McpClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private var _isConnected = false
    override val isConnected: Boolean
        get() = _isConnected

    @Volatile
    private var negotiatedProtocolVersion: String = McpProtocolConstants.LATEST_PROTOCOL_VERSION
    override val protocolVersion: String
        get() = negotiatedProtocolVersion

    @Volatile
    private var remoteServerVersion: String = "1.0.0"
    override val serverVersion: String
        get() = remoteServerVersion

    @Volatile
    private var mcpSessionId: String? = null

    override suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        mcpSessionId = null
        var lastError: Throwable? = null
        for (candidateVersion in McpProtocolConstants.SUPPORTED_PROTOCOL_VERSIONS) {
            try {
                val initParams = buildJsonObject {
                    put("protocolVersion", candidateVersion)
                    put("capabilities", buildJsonObject {
                        put("tools", buildJsonObject { put("listChanged", true) })
                        put("resources", buildJsonObject { put("subscribe", false); put("listChanged", true) })
                        put("prompts", buildJsonObject { put("listChanged", true) })
                    })
                    put("clientInfo", buildJsonObject {
                        put("name", "AgentX-Client")
                        put("version", "1.5.0")
                    })
                }

                val request = McpRequest(
                    id = UUID.randomUUID().toString(),
                    method = "initialize",
                    params = initParams
                )

                val response = sendRpcRequest(request)
                if (response.error != null) {
                    lastError = Exception("MCP initialize failed: ${response.error.message} (code ${response.error.code})")
                    continue
                }

                val resObj = response.result?.jsonObject
                negotiatedProtocolVersion = resObj?.get("protocolVersion")?.jsonPrimitive?.contentOrNull
                    ?: candidateVersion
                remoteServerVersion = resObj?.get("serverInfo")?.jsonObject
                    ?.get("version")?.jsonPrimitive?.contentOrNull
                    ?: remoteServerVersion

                // Complete MCP handshake with notifications/initialized
                runCatching {
                    sendNotification(McpNotification(method = "notifications/initialized"))
                }

                _isConnected = true
                return@withContext Result.success(Unit)
            } catch (e: Exception) {
                lastError = e
                // Fail fast on network/connect timeouts or unreachable hosts without retrying older protocol versions
                if (e is java.net.SocketTimeoutException ||
                    e is java.net.ConnectException ||
                    e is java.net.UnknownHostException ||
                    (e is java.io.IOException && e.message?.contains("HTTP", ignoreCase = true) != true)
                ) {
                    break
                }
            }
        }
        _isConnected = false
        Result.failure(lastError ?: Exception("Failed to initialize MCP server"))
    }

    override suspend fun ping(): Result<Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val response = executeRpcWithRecovery(
                McpRequest(
                    id = UUID.randomUUID().toString(),
                    method = "ping",
                    params = buildJsonObject {}
                )
            )
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (response.error != null) {
                Result.failure(Exception("MCP ping error: ${response.error.message}"))
            } else {
                _isConnected = true
                Result.success(elapsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun listTools(): List<ToolDefinition> = withContext(Dispatchers.IO) {
        if (!_isConnected) {
            initialize().getOrNull()
        }

        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "tools/list",
            params = buildJsonObject {}
        )

        try {
            val response = executeRpcWithRecovery(request)
            val result = response.result?.jsonObject ?: return@withContext emptyList()
            val toolsArray = result["tools"]?.jsonArray ?: return@withContext emptyList()

            toolsArray.mapNotNull { element ->
                try {
                    val toolObj = element.jsonObject
                    val name = toolObj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val description = toolObj["description"]?.jsonPrimitive?.contentOrNull ?: ""
                    val inputSchema = toolObj["inputSchema"]?.jsonObject

                    val parameters = parseSchemaParameters(inputSchema)

                    ToolDefinition(
                        name = name,
                        description = description,
                        permissionLevel = ToolPermissionLevel.SAFE,
                        parameters = parameters
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun callTool(name: String, arguments: JsonObject): ToolExecutionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val callId = UUID.randomUUID().toString()

        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }

        val request = McpRequest(
            id = callId,
            method = "tools/call",
            params = params
        )

        try {
            val response = executeRpcWithRecovery(request)
            val duration = System.currentTimeMillis() - start

            if (response.error != null) {
                return@withContext ToolExecutionResult(
                    callId = callId,
                    toolName = name,
                    isSuccess = false,
                    output = "",
                    error = "MCP server error: ${response.error.message} (${response.error.code})",
                    executionDurationMs = duration
                )
            }

            val resultObj = response.result?.jsonObject
            val contentArray = resultObj?.get("content")?.jsonArray
            val outputText = if (contentArray != null && contentArray.isNotEmpty()) {
                contentArray.joinToString("\n") { item ->
                    item.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: item.toString()
                }
            } else {
                resultObj?.toString() ?: ""
            }

            val isError = resultObj?.get("isError")?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false

            ToolExecutionResult(
                callId = callId,
                toolName = name,
                isSuccess = !isError,
                output = outputText,
                error = if (isError) outputText else null,
                executionDurationMs = duration
            )
        } catch (e: Exception) {
            ToolExecutionResult(
                callId = callId,
                toolName = name,
                isSuccess = false,
                output = "",
                error = "Network or MCP communication failure: ${e.message}",
                executionDurationMs = System.currentTimeMillis() - start
            )
        }
    }

    override suspend fun listResources(): List<McpResource> = withContext(Dispatchers.IO) {
        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "resources/list",
            params = buildJsonObject {}
        )
        try {
            val response = executeRpcWithRecovery(request)
            val resourcesArray = response.result?.jsonObject?.get("resources")?.jsonArray ?: return@withContext emptyList()
            resourcesArray.mapNotNull { element ->
                try {
                    val obj = element.jsonObject
                    McpResource(
                        uri = obj["uri"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                        name = obj["name"]?.jsonPrimitive?.content ?: "",
                        description = obj["description"]?.jsonPrimitive?.contentOrNull,
                        mimeType = obj["mimeType"]?.jsonPrimitive?.contentOrNull
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun listResourceTemplates(): List<McpResourceTemplate> = withContext(Dispatchers.IO) {
        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "resources/templates/list",
            params = buildJsonObject {}
        )
        try {
            val response = executeRpcWithRecovery(request)
            val templatesArray = response.result?.jsonObject?.get("resourceTemplates")?.jsonArray
                ?: return@withContext emptyList()
            templatesArray.mapNotNull { element ->
                try {
                    val obj = element.jsonObject
                    McpResourceTemplate(
                        uriTemplate = obj["uriTemplate"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                        name = obj["name"]?.jsonPrimitive?.content ?: "",
                        description = obj["description"]?.jsonPrimitive?.contentOrNull,
                        mimeType = obj["mimeType"]?.jsonPrimitive?.contentOrNull
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun readResource(uri: String): Result<McpResourceContent> = withContext(Dispatchers.IO) {
        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "resources/read",
            params = buildJsonObject { put("uri", uri) }
        )
        try {
            val response = executeRpcWithRecovery(request)
            if (response.error != null) {
                return@withContext Result.failure(
                    Exception("MCP resource error: ${response.error.message} (${response.error.code})")
                )
            }
            val contentsArray = response.result?.jsonObject?.get("contents")?.jsonArray
            val first = contentsArray?.firstOrNull()?.jsonObject
                ?: return@withContext Result.failure(Exception("No resource content found"))

            Result.success(
                McpResourceContent(
                    uri = first["uri"]?.jsonPrimitive?.content ?: uri,
                    mimeType = first["mimeType"]?.jsonPrimitive?.contentOrNull,
                    text = first["text"]?.jsonPrimitive?.contentOrNull,
                    blob = first["blob"]?.jsonPrimitive?.contentOrNull
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun listPrompts(): List<McpPrompt> = withContext(Dispatchers.IO) {
        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "prompts/list",
            params = buildJsonObject {}
        )
        try {
            val response = executeRpcWithRecovery(request)
            val promptsArray = response.result?.jsonObject?.get("prompts")?.jsonArray ?: return@withContext emptyList()
            promptsArray.mapNotNull { element ->
                try {
                    val obj = element.jsonObject
                    val args = obj["arguments"]?.jsonArray?.mapNotNull { argEl ->
                        val aObj = argEl.jsonObject
                        val argName = aObj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        McpPromptArgument(
                            name = argName,
                            description = aObj["description"]?.jsonPrimitive?.contentOrNull,
                            required = aObj["required"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
                        )
                    } ?: emptyList()
                    McpPrompt(
                        name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                        description = obj["description"]?.jsonPrimitive?.contentOrNull,
                        arguments = args
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun getPrompt(
        name: String,
        arguments: Map<String, String>
    ): Result<List<McpPromptMessage>> = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("name", name)
            if (arguments.isNotEmpty()) {
                putJsonObject("arguments") {
                    arguments.forEach { (k, v) -> put(k, v) }
                }
            }
        }
        val request = McpRequest(
            id = UUID.randomUUID().toString(),
            method = "prompts/get",
            params = params
        )
        try {
            val response = executeRpcWithRecovery(request)
            if (response.error != null) {
                return@withContext Result.failure(
                    Exception("MCP prompt error: ${response.error.message} (${response.error.code})")
                )
            }
            val messagesArray = response.result?.jsonObject?.get("messages")?.jsonArray
                ?: return@withContext Result.failure(Exception("No messages returned for prompt '$name'"))
            val parsed = messagesArray.mapNotNull { element ->
                runCatching {
                    val obj = element.jsonObject
                    McpPromptMessage(
                        role = obj["role"]?.jsonPrimitive?.contentOrNull ?: "user",
                        content = obj["content"] ?: JsonPrimitive("")
                    )
                }.getOrNull()
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        val activeSession = mcpSessionId
        _isConnected = false
        mcpSessionId = null
        if (!activeSession.isNullOrBlank()) {
            runCatching {
                val conn = URL(endpointUrl).openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "DELETE"
                    conn.setRequestProperty("Mcp-Session-Id", activeSession)
                    if (!authToken.isNullOrBlank()) {
                        conn.setRequestProperty("Authorization", "Bearer $authToken")
                    }
                    conn.connectTimeout = 2000
                    conn.readTimeout = 2000
                    conn.responseCode
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    private suspend fun executeRpcWithRecovery(request: McpRequest): McpResponse {
        return try {
            sendRpcRequest(request)
        } catch (_: McpSessionExpiredException) {
            mcpSessionId = null
            _isConnected = false
            initialize().getOrThrow()
            sendRpcRequest(request)
        }
    }

    private fun sendNotification(notification: McpNotification) {
        val url = URL(endpointUrl)
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json, text/event-stream")
            mcpSessionId?.let { conn.setRequestProperty("Mcp-Session-Id", it) }
            if (!authToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $authToken")
            }
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            val body = json.encodeToString(notification)
            conn.outputStream.use { os ->
                os.write(body.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    private fun sendRpcRequest(request: McpRequest): McpResponse {
        val url = URL(endpointUrl)
        val conn = url.openConnection() as HttpURLConnection
        val sentSessionId = mcpSessionId
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json, text/event-stream")
            sentSessionId?.let { conn.setRequestProperty("Mcp-Session-Id", it) }
            if (!authToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $authToken")
            }
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.doInput = true

            val requestBody = json.encodeToString(request)
            conn.outputStream.use { os ->
                os.write(requestBody.toByteArray(Charsets.UTF_8))
                os.flush()
            }

            conn.getHeaderField("Mcp-Session-Id")?.takeIf { it.isNotBlank() }?.let {
                mcpSessionId = it
            }

            val statusCode = conn.responseCode
            val inputStream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val rawText = inputStream?.let { BufferedReader(InputStreamReader(it)).use { reader -> reader.readText() } }.orEmpty()

            if (sentSessionId != null && request.method != "initialize" && statusCode in SESSION_EXPIRED_CODES) {
                throw McpSessionExpiredException("HTTP $statusCode (MCP session expired)")
            }
            if (statusCode >= 400 && !rawText.trimStart().startsWith("{") && !rawText.contains("data:")) {
                throw java.io.IOException("HTTP $statusCode from MCP endpoint $endpointUrl${if (rawText.isNotBlank()) ": ${rawText.take(160)}" else ""}")
            }

            val jsonPayload = extractJsonFromPossiblySse(rawText)
            return json.decodeFromString<McpResponse>(jsonPayload)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractJsonFromPossiblySse(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        // Streamable HTTP MCP servers may return text/event-stream with data: lines
        val dataLines = trimmed.lines()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
        return dataLines.lastOrNull() ?: trimmed
    }

    private fun parseSchemaParameters(schema: JsonObject?): List<ToolParameter> {
        if (schema == null) return emptyList()
        val properties = schema["properties"]?.jsonObject ?: return emptyList()
        val requiredList = schema["required"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()

        return properties.map { (paramName, element) ->
            val paramObj = element.jsonObject
            val type = paramObj["type"]?.jsonPrimitive?.contentOrNull ?: "string"
            val desc = paramObj["description"]?.jsonPrimitive?.contentOrNull ?: ""
            val isRequired = requiredList.contains(paramName)
            val enumValues = paramObj["enum"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: emptyList()
            ToolParameter(
                name = paramName,
                type = type,
                description = desc,
                isRequired = isRequired,
                enumValues = enumValues
            )
        }
    }

    private class McpSessionExpiredException(message: String) : java.io.IOException(message)

    private companion object {
        val SESSION_EXPIRED_CODES = setOf(401, 404, 410)
    }
}
