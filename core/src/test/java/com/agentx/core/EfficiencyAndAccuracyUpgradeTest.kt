package com.agentx.core

import com.agentx.core.agent.orchestrator.ReActToolLoop
import com.agentx.core.agent.tools.LocalMcpClient
import com.agentx.core.agent.tools.SystemTimeTool
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.context.ContextAttentionManager
import com.agentx.core.context.MemoryAndMcpCoordinator
import com.agentx.core.inference.util.StreamingRepetitionGuard
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryTier
import com.agentx.core.rag.DocumentChunk
import com.agentx.core.rag.InMemoryVectorStore
import com.agentx.core.rag.RagEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EfficiencyAndAccuracyUpgradeTest {

    @Test
    fun ragLexicalPreservesShortClinicalAcronymsAndWordBoundaries() = runTest {
        val store = InMemoryVectorStore()
        store.insertChunks(
            listOf(
                DocumentChunk(
                    id = "c_overdose",
                    documentId = "doc_tox",
                    chunkIndex = 0,
                    text = "Acetaminophen overdose protocol requires N-acetylcysteine infusion.",
                    tokenCount = 8
                ),
                DocumentChunk(
                    id = "c_dose_o2",
                    documentId = "doc_resp",
                    chunkIndex = 1,
                    text = "Titrate O2 target SpO2 88-92% and verify starting dose in COPD flare.",
                    tokenCount = 13
                )
            )
        )

        // "dose" + "O2" should rank c_dose_o2 above c_overdose without false substring match on "overdose"
        val hits = store.searchLexical("what is the O2 dose", topK = 2)
        assertTrue(hits.isNotEmpty())
        assertEquals("c_dose_o2", hits.first().chunkId)
        assertFalse(hits.any { it.chunkId == "c_overdose" })
    }

    @Test
    fun ragEngineReactiveFlowsAndMemorySyncReflectUploadsAndRemovals() = runTest {
        val rag = RagEngine()
        val mem = DefaultLongTermMemoryManager()

        rag.ingestText(
            text = "Hypertension target BP is below 130/80 mmHg in high risk adults.",
            documentId = "doc_bp",
            fileName = "bp_guideline.pdf"
        )
        assertEquals(1, rag.documentsFlow.value.size)
        assertEquals("bp_guideline.pdf", rag.documentsFlow.value.first().fileName)
        assertTrue(rag.documentsFlow.value.first().chunkCount >= 1)

        MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
            memoryManager = mem,
            ragDocNames = rag.indexedDocuments.map { it.second }
        )
        val recentBefore = mem.listByTier(MemoryTier.RECENT)
        assertTrue(recentBefore.any { it.key == "cap_session_rag" && it.content.contains("bp_guideline.pdf") })

        rag.clearAllDocuments()
        assertTrue(rag.documentsFlow.value.isEmpty())
        MemoryAndMcpCoordinator.syncRagCapabilityToMemory(memoryManager = mem, ragDocNames = emptyList())
        assertFalse(mem.listByTier(MemoryTier.RECENT).any { it.key == "cap_session_rag" })
    }

    @Test
    fun reactBalancedJsonExtractorHandlesTrailingBracesAndEscapedQuotes() {
        val llmReply = """
            I will look up the guideline first.
            TOOL_CALL: {"tool": "tool_rag_search", "args": {"query": "stage \"3\" hypertension", "filters": {"year": 2026}}}
            Note: unrelated brace block {ignore: me} appears after the tool call.
        """.trimIndent()

        val parsed = ReActToolLoop.parseToolCall(llmReply)
        assertNotNull(parsed)
        assertEquals("tool_rag_search", parsed!!.toolId)
        val extractedQuery = ReActToolLoop.extractStringArg(parsed.argumentsJson, "query")
        assertEquals("stage \"3\" hypertension", extractedQuery)
    }

    @Test
    fun mcpRegistryReconcileRestoresBlockedServerToolsWhenSwitchingBackOnline() = runTest {
        var remoteAllowed = false
        val toolRegistry = ToolRegistry()
        val mem = DefaultLongTermMemoryManager()
        val registry = McpServerRegistry(
            toolRegistry = toolRegistry,
            memoryManager = mem,
            isRemoteExecutionAllowed = { remoteAllowed }
        )
        val remoteLikeClient = LocalMcpClient("Remote-Hub-MCP", listOf(SystemTimeTool()))

        // Register while policy blocks remote servers
        val blockedResult = registry.registerServer(remoteLikeClient, endpointUrl = "http://10.0.0.5:8080/mcp", isLocal = false)
        assertTrue(blockedResult.isFailure)
        assertNullOrEmpty(toolRegistry.getDefinitionsForSource("Remote-Hub-MCP"))
        assertTrue(mem.listByTier(MemoryTier.REMOTE).any { it.key.contains("Remote_Hub_MCP") })

        // Flip policy to allow remote execution & reconcile
        remoteAllowed = true
        registry.reconcilePolicyAndMemory()
        val restoredTools = toolRegistry.getDefinitionsForSource("Remote-Hub-MCP")
        assertEquals(1, restoredTools.size)
        assertEquals("system_time", restoredTools.first().name)
        assertTrue(mem.listByTier(MemoryTier.RECENT).any { it.key.contains("Remote_Hub_MCP") && it.isUsableInCurrentChat })
    }

    @Test
    fun streamingGuardWindowHandlesLongValidResponsesAndCatchesLoops() {
        val guard = StreamingRepetitionGuard()
        val longChunk = (1..120).joinToString(" ") { idx -> "Paragraph_$idx provides distinct clinical reasoning." }
        longChunk.chunked(12).forEach { part ->
            assertTrue(guard.append(part))
        }
        assertFalse(guard.loopDetected)

        val loopGuard = StreamingRepetitionGuard()
        val repeatedBlock = "This sentence repeats identically forever. "
        assertTrue(loopGuard.append(repeatedBlock))
        assertTrue(loopGuard.append(repeatedBlock))
        assertFalse(loopGuard.append(repeatedBlock))
        assertTrue(loopGuard.loopDetected)
        assertEquals(repeatedBlock.trimEnd(), loopGuard.cleanText())
    }

    @Test
    fun contextAttentionEstimateTokensHandlesWhitespaceWithoutAllocation() {
        assertEquals(0, ContextAttentionManager.estimateTokens("   \n\t  "))
        val tokens = ContextAttentionManager.estimateTokens("Acute coronary syndrome workup with serial troponins")
        assertTrue(tokens in 8..20)
    }

    private fun assertNullOrEmpty(list: List<*>?) {
        assertTrue(list == null || list.isEmpty())
    }
}
