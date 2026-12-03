package com.agentx.medical

import com.agentx.medical.core.inference.InferenceRequest
import com.agentx.medical.core.inference.ModelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicalGpuDefaultsTest {
    @Test
    fun medicalModelConfigAndRequestDefaultsSupportGpuAndGrammar() {
        val cfg = ModelConfig(modelId = "med1", modelPath = "/tmp/med.gguf")
        assertEquals(-1, cfg.gpuLayers)
        assertTrue(cfg.flashAttention)
        assertTrue(cfg.kvQuantQ8)

        val req = InferenceRequest(prompt = "Return structured triage", grammar = "root ::= object")
        assertEquals("root ::= object", req.grammar)
        assertNull(InferenceRequest(prompt = "Plain consult").grammar)
    }
}
