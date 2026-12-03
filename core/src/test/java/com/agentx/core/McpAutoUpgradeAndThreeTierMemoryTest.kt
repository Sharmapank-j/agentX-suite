package com.agentx.core

import com.agentx.core.agent.tools.CalculatorTool
import com.agentx.core.agent.tools.LocalMcpClient
import com.agentx.core.agent.tools.MemoryStatusTool
import com.agentx.core.agent.tools.SystemTimeTool
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.context.AttentionBudget
import com.agentx.core.context.ContextAttentionManager
import com.agentx.core.context.ContextMessage
import com.agentx.core.context.MemoryAndMcpCoordinator
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryTier
import com.agentx.core.memory.MemoryType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpAutoUpgradeAndThreeTierMemoryTest {

    @Test
    fun `three tier memory gives distinct perspectives for instant, recent, and remote`() = runBlocking {
        val manager = DefaultLongTermMemoryManager()

        // 1. Store Instant results scoped to two separate conversations
        val c1 = manager.captureInstantResult(
            conversationId = "conv_1",
            userPrompt = "Calculate creatinine clearance for 65kg male Cr 1.4",
            assistantResponse = "Calculated CrCl is 52.3 mL/min. Adjust dofetilide dose accordingly.",
            toolSummary = "tool_clinical_calc"
        )
        assertNotNull(c1)
        assertEquals(MemoryTier.INSTANT, c1!!.resolvedTier)

        manager.captureInstantResult(
            conversationId = "conv_2",
            userPrompt = "Plan weekend hike",
            assistantResponse = "Recommended 8 km loop trail with 400m elevation gain."
        )

        // 2. Sync active RECENT capabilities and unavailable REMOTE capabilities
        MemoryAndMcpCoordinator.syncSessionCapabilities(
            memoryManager = manager,
            ragDocNames = listOf("cardiology_guidelines.pdf"),
            inferenceModeLabel = "LOCAL_ONLY",
            isLocalOnlyMode = true,
            webCapabilityEnabled = false
        )

        // Query 3-tier perspective for conv_1
        val snapshotConv1 = manager.queryThreeTierContext(
            query = "dose adjustments guidelines",
            conversationId = "conv_1"
        )

        // Tier 1: Instant only has conv_1 result, NOT conv_2 hike result
        assertEquals(1, snapshotConv1.instantMemories.size)
        assertTrue(snapshotConv1.instantMemories.first().content.contains("52.3 mL/min"))
        assertFalse(snapshotConv1.instantMemories.any { it.content.contains("hike") })

        // Tier 2: Recent has usable capabilities (RAG doc, LOCAL_ONLY mode)
        assertTrue(snapshotConv1.recentCapabilities.any { it.content.contains("cardiology_guidelines.pdf") })

        // Tier 3: Remote has unavailable capabilities marked unusable at present
        assertTrue(snapshotConv1.remoteStandbyMemories.any {
            !it.isUsableInCurrentChat && it.unavailabilityReason?.contains("LOCAL_ONLY") == true
        })

        // Verify ContextAttentionManager formats all three perspectives distinctly
        val optimized = ContextAttentionManager.buildOptimizedPrompt(
            systemPrompt = "Clinical assistant",
            history = listOf(ContextMessage("u1", "user", content = "What next?")),
            currentPrompt = "Confirm antibiotic renal dosing.",
            budget = AttentionBudget(maxContextTokens = 2048, maxOutputTokens = 512),
            threeTierSnapshot = snapshotConv1
        )
        assertTrue(optimized.fullPrompt.contains("### Instant Memory (Current Chat Useful Results):"))
        assertTrue(optimized.fullPrompt.contains("### Recent Memory (Active Capabilities & Context Usable Now):"))
        assertTrue(optimized.fullPrompt.contains("### Remote Memory (Offline / Not Usable At Present — Reference Only):"))
        assertTrue(optimized.fullPrompt.contains("52.3 mL/min"))
        assertTrue(optimized.fullPrompt.contains("cardiology_guidelines.pdf"))
        assertTrue(optimized.fullPrompt.contains("Not usable at present"))
    }

    @Test
    fun `mcp registry auto-upgrades tools and reconciles recent vs remote memory`() = runBlocking {
        val memoryManager = DefaultLongTermMemoryManager()
        val toolRegistry = ToolRegistry()
        var allowRemote = true

        val mcpRegistry = McpServerRegistry(
            toolRegistry = toolRegistry,
            memoryManager = memoryManager,
            isRemoteExecutionAllowed = { allowRemote }
        )

        val localClient = LocalMcpClient(
            serverName = "Upgradable-MCP",
            initialTools = listOf(CalculatorTool(), SystemTimeTool()),
            initialServerVersion = "1.0.0"
        )
        val reg1 = mcpRegistry.registerServer(localClient, isLocal = false, autoUpdateEnabled = true)
        assertTrue(reg1.isSuccess)
        assertNotNull(toolRegistry.get("calculator"))
        assertNotNull(toolRegistry.get("system_time"))
        assertNull(toolRegistry.get("memory_status"))

        // Verify active MCP tools appear in RECENT memory
        assertTrue(memoryManager.listByTier(MemoryTier.RECENT).any { it.key == "cap_mcp_Upgradable_MCP" })
        assertTrue(memoryManager.listByTier(MemoryTier.REMOTE).none { it.key == "cap_mcp_Upgradable_MCP" })

        // Upgrade server tools & version (remove system_time, add memory_status, bump 1.0.0 -> 2.0.0)
        localClient.upgradeTools(
            tools = listOf(CalculatorTool(), MemoryStatusTool()),
            newServerVersion = "2.0.0"
        )
        val syncRes = mcpRegistry.syncServer("Upgradable-MCP")
        assertTrue(syncRes.isSuccess)
        val upgradedDesc = syncRes.getOrThrow()
        assertEquals(2, upgradedDesc.revision)
        assertEquals("2.0.0", upgradedDesc.serverVersion)
        assertNotNull(upgradedDesc.upgradeNote)
        assertTrue(mcpRegistry.syncEvents.value.isNotEmpty())

        // Verify ToolRegistry atomically hot-swapped tools
        assertNotNull(toolRegistry.get("calculator"))
        assertNotNull(toolRegistry.get("memory_status"))
        assertNull("Stale tool removed during MCP upgrade", toolRegistry.get("system_time"))

        // Switch policy to LOCAL_ONLY -> remote MCP must be demoted to REMOTE memory & removed from ToolRegistry
        allowRemote = false
        mcpRegistry.reconcilePolicyAndMemory()
        assertNull(toolRegistry.get("calculator"))
        assertTrue(mcpRegistry.serverDescriptors.value.first().isPolicyBlocked)
        assertTrue(memoryManager.listByTier(MemoryTier.REMOTE).any {
            it.key == "cap_mcp_Upgradable_MCP" && !it.isUsableInCurrentChat
        })
        assertTrue(memoryManager.listByTier(MemoryTier.RECENT).none { it.key == "cap_mcp_Upgradable_MCP" })

        // Re-enable remote policy -> restores tools and promotes back to RECENT memory
        allowRemote = true
        mcpRegistry.reconcilePolicyAndMemory()
        assertNotNull(toolRegistry.get("calculator"))
        assertFalse(mcpRegistry.serverDescriptors.value.first().isPolicyBlocked)
        assertTrue(memoryManager.listByTier(MemoryTier.RECENT).any {
            it.key == "cap_mcp_Upgradable_MCP" && it.isUsableInCurrentChat
        })
    }
}
