package com.agentx.admin

import com.agentx.admin.server.LocalModelServerEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class LocalModelServerEngineTest {
    @Test fun curatedCatalogIsDiscoveryOnlyUntilUserImportsWeights() {
        val engine = LocalModelServerEngine()
        assertTrue(engine.curatedCatalog.isNotEmpty())
        assertTrue(engine.curatedCatalog.none { it.isLoaded || it.isServing })
        assertFalse(engine.activeModel.isLoaded)
        assertFalse(engine.activeModel.isServing)
        assertEquals(com.agentx.admin.models.LocalModelStatus.NOT_LOADED, engine.status)
        assertEquals(0L, engine.activeModel.memoryFootprintMb)
    }

    @Test fun refusesToMarkCatalogEntryAsLoaded() = runTest {
        val engine = LocalModelServerEngine()
        assertFalse(engine.loadModel(engine.curatedCatalog.first().id))
        assertFalse(engine.activeModel.isLoaded)
        assertFalse(engine.activeModel.isServing)
        assertEquals(com.agentx.admin.models.LocalModelStatus.NOT_LOADED, engine.status)
    }

    @Test fun unknownModelMetadataIsNotGuessedFromFileSize() {
        assertEquals("Unknown", LocalModelServerEngine.detectParameters("custom-model.gguf", 7L * 1024 * 1024 * 1024))
        assertEquals("Unknown", LocalModelServerEngine.detectQuantization("custom-model.gguf"))
        assertEquals(0L, LocalModelServerEngine.computeLayerStreamingRamMb(7L * 1024 * 1024 * 1024))
    }

    @Test fun generationFailsInsteadOfReturningMockTokens() = runTest {
        val engine = LocalModelServerEngine()
        try {
            engine.generateCompletionSync("test prompt")
            fail("No real inference runtime is configured")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("Load a local GGUF model"))
        }
    }

    @Test fun defaultCpuThreadsIsOneLessThanTotalCores() {
        val engine = LocalModelServerEngine()
        val expected = (Runtime.getRuntime().availableProcessors() - 1).coerceAtLeast(1)
        assertEquals(expected, engine.cpuThreads)
        assertEquals(Runtime.getRuntime().availableProcessors().coerceAtLeast(1), engine.totalCpuCores)
    }

    @Test fun setCpuThreadsClampsAndUpdates() = runTest {
        val engine = LocalModelServerEngine()
        val total = engine.totalCpuCores

        // Set within valid range
        assertTrue(engine.setCpuThreads(1))
        assertEquals(1, engine.cpuThreads)

        assertTrue(engine.setCpuThreads(total))
        assertEquals(total, engine.cpuThreads)

        // Underflow clamp
        assertTrue(engine.setCpuThreads(0))
        assertEquals(1, engine.cpuThreads)

        assertTrue(engine.setCpuThreads(-5))
        assertEquals(1, engine.cpuThreads)

        // Overflow clamp
        assertTrue(engine.setCpuThreads(total + 50))
        assertEquals(total, engine.cpuThreads)
    }

    @Test fun stopGenerationIsSafeWhenNoModelLoaded() = runTest {
        val engine = LocalModelServerEngine()
        engine.stopGeneration()
        assertEquals(com.agentx.admin.models.LocalModelStatus.NOT_LOADED, engine.status)
    }

    @Test fun setEngineOptionsUpdatesFlagsAndClampsRanges() = runTest {
        val engine = LocalModelServerEngine()
        assertTrue(engine.flashAttentionEnabled)
        assertTrue(engine.kvQuantQ8Enabled)
        assertEquals(4096, engine.defaultContextLength)
        assertEquals(0.05f, engine.defaultMinP, 0.0001f)

        assertTrue(
            engine.setEngineOptions(
                flashAttention = false,
                kvQuantQ8 = false,
                contextLength = 32768,
                minP = 0.9f
            )
        )
        assertFalse(engine.flashAttentionEnabled)
        assertFalse(engine.kvQuantQ8Enabled)
        assertEquals(8192, engine.defaultContextLength)
        assertEquals(0.5f, engine.defaultMinP, 0.0001f)

        assertTrue(
            engine.setEngineOptions(
                flashAttention = true,
                kvQuantQ8 = true,
                contextLength = 256,
                minP = -0.2f
            )
        )
        assertTrue(engine.flashAttentionEnabled)
        assertTrue(engine.kvQuantQ8Enabled)
        assertEquals(1024, engine.defaultContextLength)
        assertEquals(0.0f, engine.defaultMinP, 0.0001f)
    }
}
