package com.agentx.core

import com.agentx.core.agent.actions.McpGetPromptTool
import com.agentx.core.agent.actions.McpReadResourceTool
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.agent.tools.mcp.HttpMcpClient
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.context.AttentionBudget
import com.agentx.core.context.ContextAttentionManager
import com.agentx.core.context.ContextMessage
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryTier
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AttentionAndMcpUpgradeTest {

    @Test
    fun `attention sink and query salience recall preserve key earlier turns under tight budget`() {
        val history = listOf(
            ContextMessage(
                id = "m0",
                role = "user",
                content = "Patient baseline creatinine is 2.4 mg/dL with stage 3b CKD.",
                importance = 0.7f
            ),
            ContextMessage(
                id = "m1",
                role = "assistant",
                content = "Understood. Baseline renal impairment noted."
            ),
            ContextMessage(
                id = "m2",
                role = "user",
                content = "Thanks for checking quickly. On another note, the weather outside the hospital wing has been quite rainy all morning and parking on the third deck filled up early before shift change around seven o'clock."
            ),
            ContextMessage(
                id = "m3",
                role = "assistant",
                content = "You are welcome, happy to assist further whenever you have another chart note, administrative reminder, or scheduling item to organize between morning and afternoon rounds today."
            ),
            ContextMessage(
                id = "m4",
                role = "user",
                content = "Important update: vancomycin trough resulted at 24.5 mcg/mL on Monday per nephrology consult.",
                importance = 0.8f
            ),
            ContextMessage(
                id = "m5",
                role = "assistant",
                content = "Acknowledged the vancomycin level from Monday and added it to the ongoing chart log while preparing afternoon discharge paperwork, family visitor passes, and routine dietary order reviews."
            ),
            ContextMessage(
                id = "m6",
                role = "user",
                content = "Can we review the dietary sheet, visitor parking instructions, and cafeteria hours again later tonight when family arrives for the evening visit on the fourth floor east wing?"
            ),
            ContextMessage(
                id = "m7",
                role = "assistant",
                content = "Sure, I have queued the dietary handout notes, cafeteria schedule, and visitor lounge directions for tonight's visit with your family after evening nursing handoff finishes."
            )
        )

        val optimized = ContextAttentionManager.buildOptimizedPrompt(
            systemPrompt = "Clinical decision assistant",
            history = history,
            currentPrompt = "Should tonight's vancomycin dose be held given the trough value?",
            budget = AttentionBudget(
                maxContextTokens = 640,
                maxOutputTokens = 128
            )
        )

        assertTrue("Expected initial user sink turn preserved", optimized.anchorPreserved)
        assertTrue("Expected salient middle turn recalled", optimized.recalledMessageCount >= 1)
        assertTrue("Expected utilization telemetry in 1..100", optimized.budgetUtilizationPct in 1..100)
        assertTrue(
            "Expected Anchor Sink and recalled middle turn in full prompt",
            optimized.fullPrompt.contains("2.4 mg/dL") && optimized.fullPrompt.contains("24.5 mcg/mL")
        )
    }

    @Test
    fun `http mcp client and registry support enums, resources, prompts, session recovery and delete`() = runBlocking {
        val json = Json { ignoreUnknownKeys = true }
        val sessionCounter = AtomicInteger(0)
        val activeSession = AtomicReference("sess-1")
        val expireNextSessionCheck = AtomicBoolean(false)
        val deleteCalled = AtomicBoolean(false)
        val running = AtomicBoolean(true)

        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (running.get()) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching {
                    socket.soTimeout = 5000
                    val input = BufferedInputStream(socket.getInputStream())
                    val reqLine = readAsciiLine(input)
                    if (reqLine.isEmpty()) {
                        socket.close()
                        return@runCatching
                    }
                    val methodVerb = reqLine.substringBefore(' ').uppercase()
                    val headers = linkedMapOf<String, String>()
                    while (true) {
                        val h = readAsciiLine(input)
                        if (h.isEmpty()) break
                        val colon = h.indexOf(':')
                        if (colon > 0) {
                            headers[h.substring(0, colon).trim().lowercase()] = h.substring(colon + 1).trim()
                        }
                    }
                    val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                    val bodyBytes = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)
                    val bodyText = bodyBytes.toString(Charsets.UTF_8)

                    fun writeHttpResponse(code: Int, reason: String, extraHeaders: Map<String, String>, respBody: ByteArray) {
                        val headerText = buildString {
                            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
                            append("Connection: close\r\n")
                            append("Content-Length: ").append(respBody.size).append("\r\n")
                            extraHeaders.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
                            append("\r\n")
                        }
                        socket.getOutputStream().use { out ->
                            out.write(headerText.toByteArray(Charsets.US_ASCII))
                            if (respBody.isNotEmpty()) out.write(respBody)
                            out.flush()
                        }
                    }

                    if (methodVerb == "DELETE") {
                        deleteCalled.set(true)
                        writeHttpResponse(204, "No Content", emptyMap(), ByteArray(0))
                        socket.close()
                        return@runCatching
                    }

                    val reqObj = json.parseToJsonElement(bodyText).jsonObject
                    val rpcMethod = reqObj["method"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val id = reqObj["id"]?.jsonPrimitive?.contentOrNull
                    val incomingSession = headers["mcp-session-id"]

                    if (rpcMethod != "initialize" && expireNextSessionCheck.getAndSet(false) && incomingSession != null) {
                        writeHttpResponse(
                            404,
                            "Not Found",
                            mapOf("Content-Type" to "application/json"),
                            "{\"error\":\"expired\"}".toByteArray(Charsets.UTF_8)
                        )
                        socket.close()
                        return@runCatching
                    }

                    if (id == null || rpcMethod.startsWith("notifications/")) {
                        writeHttpResponse(
                            202,
                            "Accepted",
                            mapOf("Content-Type" to "application/json"),
                            "{\"status\":\"accepted\"}".toByteArray(Charsets.UTF_8)
                        )
                        socket.close()
                        return@runCatching
                    }

                    val respHeaders = linkedMapOf("Content-Type" to "application/json")
                    val resultElement: JsonObject = when (rpcMethod) {
                        "initialize" -> {
                            val sid = "sess-${sessionCounter.incrementAndGet()}"
                            activeSession.set(sid)
                            respHeaders["Mcp-Session-Id"] = sid
                            buildJsonObject {
                                put("protocolVersion", "2025-06-18")
                                put("capabilities", buildJsonObject {})
                                put("serverInfo", buildJsonObject {
                                    put("name", "Test-Remote-MCP")
                                    put("version", "2.1.0")
                                })
                            }
                        }
                        "ping" -> buildJsonObject { put("pong", true) }
                        "tools/list" -> buildJsonObject {
                            put("tools", buildJsonArray {
                                add(buildJsonObject {
                                    put("name", "filter_models")
                                    put("description", "Filter remote models by mode")
                                    put("inputSchema", buildJsonObject {
                                        put("type", "object")
                                        put("properties", buildJsonObject {
                                            put("mode", buildJsonObject {
                                                put("type", "string")
                                                put("description", "Filter mode")
                                                put("enum", buildJsonArray {
                                                    add(JsonPrimitive("all"))
                                                    add(JsonPrimitive("loaded"))
                                                })
                                            })
                                        })
                                        put("required", buildJsonArray { add(JsonPrimitive("mode")) })
                                    })
                                })
                            })
                        }
                        "resources/list" -> buildJsonObject {
                            put("resources", buildJsonArray {
                                add(buildJsonObject {
                                    put("uri", "agentx://remote/status")
                                    put("name", "Remote Status")
                                    put("mimeType", "text/plain")
                                })
                            })
                        }
                        "resources/templates/list" -> buildJsonObject {
                            put("resourceTemplates", buildJsonArray {
                                add(buildJsonObject {
                                    put("uriTemplate", "agentx://remote/items/{id}")
                                    put("name", "Remote Item")
                                    put("mimeType", "application/json")
                                })
                            })
                        }
                        "resources/read" -> {
                            val uri = reqObj["params"]?.jsonObject?.get("uri")?.jsonPrimitive?.contentOrNull.orEmpty()
                            buildJsonObject {
                                put("contents", buildJsonArray {
                                    add(buildJsonObject {
                                        put("uri", uri)
                                        put("mimeType", "text/plain")
                                        put("text", "OK session=${activeSession.get()} uri=$uri")
                                    })
                                })
                            }
                        }
                        "prompts/list" -> buildJsonObject {
                            put("prompts", buildJsonArray {
                                add(buildJsonObject {
                                    put("name", "triage_summary")
                                    put("description", "Summarize status")
                                    put("arguments", buildJsonArray {
                                        add(buildJsonObject {
                                            put("name", "topic")
                                            put("required", false)
                                        })
                                    })
                                })
                            })
                        }
                        "prompts/get" -> {
                            val topic = reqObj["params"]?.jsonObject?.get("arguments")?.jsonObject?.get("topic")?.jsonPrimitive?.contentOrNull ?: "general"
                            buildJsonObject {
                                put("description", "Rendered triage prompt")
                                put("messages", buildJsonArray {
                                    add(buildJsonObject {
                                        put("role", "user")
                                        put("content", buildJsonObject {
                                            put("type", "text")
                                            put("text", "Summarize topic=$topic")
                                        })
                                    })
                                })
                            }
                        }
                        else -> buildJsonObject {}
                    }

                    val rpcResp = buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("id", id)
                        put("result", resultElement)
                    }.toString().toByteArray(Charsets.UTF_8)

                    writeHttpResponse(200, "OK", respHeaders, rpcResp)
                    socket.close()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val url = "http://127.0.0.1:${serverSocket.localPort}/mcp"
            val memoryManager = DefaultLongTermMemoryManager()
            val toolRegistry = ToolRegistry()
            val mcpRegistry = McpServerRegistry(toolRegistry = toolRegistry, memoryManager = memoryManager)
            val client = HttpMcpClient(serverName = "Test-Remote-MCP", endpointUrl = url)

            val syncRes = mcpRegistry.registerServer(client, endpointUrl = url, isLocal = false, autoUpdateEnabled = true)
            assertTrue(syncRes.isSuccess)
            val tools = syncRes.getOrThrow()
            assertEquals(1, tools.size)
            assertEquals(listOf("all", "loaded"), tools.first().parameters.first().enumValues)

            val desc = mcpRegistry.serverDescriptors.value.first()
            assertEquals(1, desc.resources.size)
            assertEquals(1, desc.prompts.size)
            assertEquals(1, desc.resourceCount)
            assertEquals(1, desc.promptCount)

            val recentEntry = memoryManager.listByTier(MemoryTier.RECENT).firstOrNull { it.key == "cap_mcp_Test_Remote_MCP" }
            assertNotNull(recentEntry)
            assertTrue(recentEntry!!.content.contains("agentx://remote/status"))
            assertTrue(recentEntry.content.contains("triage_summary"))

            val templates = client.listResourceTemplates()
            assertEquals(1, templates.size)
            assertEquals("agentx://remote/items/{id}", templates.first().uriTemplate)

            // Simulate expired session -> 404 triggers auto-reinitialize and succeeds transparently!
            expireNextSessionCheck.set(true)
            val readTool = McpReadResourceTool(mcpRegistry)
            val readResult = readTool.execute("{\"uri\":\"agentx://remote/status\"}")
            assertTrue(readResult.isSuccess)
            assertTrue(readResult.output.contains("session=sess-2"))

            val promptTool = McpGetPromptTool(mcpRegistry)
            val promptResult = promptTool.execute("{\"name\":\"triage_summary\",\"argumentsJson\":\"{\\\"topic\\\":\\\"renal\\\"}\"}")
            assertTrue(promptResult.isSuccess)
            assertTrue(promptResult.output.contains("topic=renal"))

            mcpRegistry.setServerAutoUpdate("Test-Remote-MCP", false)
            assertFalse(mcpRegistry.serverDescriptors.value.first().autoUpdateEnabled)

            assertTrue(mcpRegistry.pingServer("Test-Remote-MCP").isSuccess)

            mcpRegistry.unregisterServer("Test-Remote-MCP")
            assertTrue("Expected HTTP DELETE on MCP disconnect", deleteCalled.get())
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            serverThread.join(1000)
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String {
        val bytes = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) bytes.write(b)
        }
        return bytes.toString("US-ASCII")
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return out
    }
}
