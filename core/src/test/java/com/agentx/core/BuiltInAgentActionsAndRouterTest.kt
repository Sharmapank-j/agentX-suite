package com.agentx.core

import com.agentx.core.agent.actions.AgentActionOutcome
import com.agentx.core.agent.actions.AgentActionRequest
import com.agentx.core.agent.actions.AgentActionType
import com.agentx.core.agent.actions.AgentRuntimeHost
import com.agentx.core.agent.actions.BuiltInAgentToolkitFactory
import com.agentx.core.agent.actions.BuiltInUnitConverter
import com.agentx.core.agent.actions.DeviceTelemetrySnapshot
import com.agentx.core.agent.orchestrator.NaturalLanguageAgentRouter
import com.agentx.core.agent.orchestrator.ReActToolLoop
import com.agentx.core.agent.orchestrator.ReActToolSpec
import com.agentx.core.agent.tools.LocalMcpClient
import com.agentx.core.agent.tools.ToolExecutionRequest
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.rag.RagEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInAgentActionsAndRouterTest {

    @After
    fun tearDownHost() {
        AgentRuntimeHost.actionHandler = null
        AgentRuntimeHost.telemetryProvider = null
        AgentRuntimeHost.screenNavigator = null
    }

    @Test
    fun unitConverterHandlesStandardAndClinicalUnitsDeterministically() {
        val kgToLb = BuiltInUnitConverter.convert(70.0, "kg", "lb").getOrThrow()
        assertTrue(kgToLb.first in 154.0..155.0)
        assertTrue(kgToLb.second.contains("lb"))

        val tempF = BuiltInUnitConverter.convert(37.0, "C", "F").getOrThrow()
        assertEquals(98.6, tempF.first, 0.05)

        val glucoseMmol = BuiltInUnitConverter.convert(180.0, "mg/dL", "mmol/L", "glucose").getOrThrow()
        assertTrue(glucoseMmol.first in 9.9..10.1)

        val invalid = BuiltInUnitConverter.convert(10.0, "kg", "km")
        assertTrue(invalid.isFailure)
    }

    @Test
    fun reactStreamingDoesNotDoubleCallWhenNoToolUsedAndExecutesToolWhenRequested() = runBlocking {
        var callsWithoutTool = 0
        val streamedChunks = mutableListOf<String>()
        val directResult = ReActToolLoop.runStreaming(
            userPrompt = "Summarize atrial fibrillation treatment briefly.",
            systemPrompt = "You are a helpful clinician.",
            tools = listOf(ReActToolSpec("tool_math_calc", "Calculator", "{}")),
            compactInstructions = true,
            executeTool = { _, _ -> "unused" },
            generateStep = { _, _, onTok ->
                callsWithoutTool++
                val parts = listOf("Rate control ", "and anticoagulation ", "reduce stroke risk.")
                parts.forEach { onTok(it) }
                parts.joinToString("")
            },
            onStreamChunk = { streamedChunks.add(it) }
        )
        assertEquals(1, callsWithoutTool)
        assertFalse(directResult.usedTools)
        assertTrue(streamedChunks.joinToString("").contains("anticoagulation"))

        // Now verify multi-step tool invocation works cleanly
        var stepCalls = 0
        val groundedChunks = mutableListOf<String>()
        val toolResult = ReActToolLoop.runStreaming(
            userPrompt = "What is 25 * 14?",
            systemPrompt = "Assistant",
            tools = listOf(ReActToolSpec("calculator", "Math", "{\"expression\":\"...\"}")),
            executeTool = { toolId, _ ->
                assertEquals("calculator", toolId)
                "350"
            },
            generateStep = { _, _, onTok ->
                stepCalls++
                if (stepCalls == 1) {
                    val cmd = """TOOL_CALL: {"tool": "calculator", "args": {"expression": "25 * 14"}}"""
                    onTok(cmd)
                    cmd
                } else {
                    val ans = "The product of 25 and 14 is 350."
                    onTok(ans)
                    ans
                }
            },
            onStreamChunk = { groundedChunks.add(it) },
            onResetStream = { groundedChunks.clear() }
        )
        assertEquals(2, stepCalls)
        assertTrue(toolResult.usedTools)
        assertEquals(1, toolResult.steps.size)
        assertEquals("350", toolResult.steps.first().observation)
        assertTrue(groundedChunks.joinToString("").contains("350"))
    }

    @Test
    fun naturalLanguageAgentRouterExecutesActionsMemoryAndSkipsGeneralProse() = runBlocking {
        val dispatched = mutableListOf<AgentActionRequest>()
        AgentRuntimeHost.actionHandler = { req ->
            dispatched.add(req)
            AgentActionOutcome(true, "## Executed ${req.title}")
        }
        AgentRuntimeHost.telemetryProvider = {
            DeviceTelemetrySnapshot(
                deviceModel = "Test Phone",
                batteryPercent = 82,
                chargingSource = "USB",
                thermalState = "Nominal",
                networkStatus = "Connected (Wi-Fi)",
                totalRamMb = 6144,
                availableRamMb = 2800
            )
        }

        val memoryManager = DefaultLongTermMemoryManager()
        val ragEngine = RagEngine()

        // Timer intent
        val timerOut = NaturalLanguageAgentRouter.tryRoute("Set a timer for 5 minutes for Tea", memoryManager, ragEngine)
        assertNotNull(timerOut)
        assertEquals("action_set_timer", timerOut!!.executedToolId)
        assertEquals(AgentActionType.SET_TIMER, dispatched.last().type)
        assertEquals("300", dispatched.last().payload["seconds"])
        assertEquals("Tea", dispatched.last().payload["label"])

        // Alarm intent
        val alarmOut = NaturalLanguageAgentRouter.tryRoute("Set an alarm for 7:30 am Rounds", memoryManager, ragEngine)
        assertNotNull(alarmOut)
        assertEquals(AgentActionType.SET_ALARM, dispatched.last().type)
        assertEquals("7", dispatched.last().payload["hour"])
        assertEquals("30", dispatched.last().payload["minute"])

        // Navigation intent
        val navOut = NaturalLanguageAgentRouter.tryRoute("Open settings", memoryManager, ragEngine)
        assertNotNull(navOut)
        assertEquals(AgentActionType.OPEN_SCREEN, dispatched.last().type)
        assertEquals("settings", dispatched.last().payload["screen"])

        // Memory save & recall
        val rememberOut = NaturalLanguageAgentRouter.tryRoute("Remember that patient prefers metric lab units", memoryManager, ragEngine)
        assertNotNull(rememberOut)
        val recallOut = NaturalLanguageAgentRouter.tryRoute("What do you remember about metric", memoryManager, ragEngine)
        assertNotNull(recallOut)
        assertTrue(recallOut!!.markdownContent.contains("metric lab units"))

        // Telemetry (with Gboard-style trailing period and without)
        val deviceOut = NaturalLanguageAgentRouter.tryRoute("Check my battery.", memoryManager, ragEngine)
        assertNotNull(deviceOut)
        assertTrue(deviceOut!!.markdownContent.contains("82%"))
        assertTrue(deviceOut.markdownContent.contains("Connected (Wi-Fi)"))

        // General medical/educational prose must NOT be hijacked by deterministic router
        val proseOut = NaturalLanguageAgentRouter.tryRoute("Explain the mechanism of action of metformin", memoryManager, ragEngine)
        assertNull(proseOut)
    }

    @Test
    fun builtInToolkitRegistersAllMcpToolsFunctionsAndActions() = runBlocking {
        val memoryManager = DefaultLongTermMemoryManager()
        val ragEngine = RagEngine()
        ragEngine.ingestText("Hospital protocol: give aspirin 325mg chewed for ACS.", "doc_acs", fileName = "acs_protocol.txt")

        val executors = BuiltInAgentToolkitFactory.buildCoreExecutors(memoryManager, ragEngine)
        val client = LocalMcpClient("AgentX-Test-MCP", initialTools = executors)
        val toolRegistry = ToolRegistry()
        val mcpRegistry = McpServerRegistry(toolRegistry = toolRegistry, memoryManager = memoryManager)
        mcpRegistry.registerServer(client, isLocal = true, autoUpdateEnabled = true)

        val registeredNames = toolRegistry.getAllDefinitions().map { it.name }.toSet()
        assertTrue(registeredNames.contains("calculator"))
        assertTrue(registeredNames.contains("unit_convert"))
        assertTrue(registeredNames.contains("device_diagnostics"))
        assertTrue(registeredNames.contains("save_memory"))
        assertTrue(registeredNames.contains("recall_memory"))
        assertTrue(registeredNames.contains("rag_search"))
        assertTrue(registeredNames.contains("action_set_timer"))
        assertTrue(registeredNames.contains("action_open_screen"))

        val ragCall = toolRegistry.executeCall(ToolExecutionRequest("c1", "rag_search", """{"query":"aspirin"}"""))
        assertTrue(ragCall.isSuccess)
        assertTrue(ragCall.output.contains("325mg"))
    }
}
