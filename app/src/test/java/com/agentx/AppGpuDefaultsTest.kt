package com.agentx

import com.agentx.core.inference.InferenceRequest
import com.agentx.core.inference.ModelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGpuDefaultsTest {
    @Test
    fun modelConfigAndRequestDefaultsSupportGpuAndGrammar() {
        val cfg = ModelConfig(modelId = "m1", modelPath = "/tmp/m.gguf")
        assertEquals(-1, cfg.gpuLayers)
        assertTrue(cfg.flashAttention)
        assertTrue(cfg.kvQuantQ8)

        val req = InferenceRequest(prompt = "Return json", grammar = "root ::= object")
        assertEquals("root ::= object", req.grammar)
        assertNull(InferenceRequest(prompt = "Plain").grammar)
    }
}
