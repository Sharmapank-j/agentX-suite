package com.agentx

import com.agentx.core.formatting.MarkdownRichParser
import com.agentx.core.inference.InferenceRequest
import com.agentx.core.inference.ModelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownAndEngineUiTest {

    @Test
    fun parseMarkdownBlocksRecognizesHorizontalRulesAndCodeBlocks() {
        val md = """
            # Title
            ---
            ```kotlin
            fun ok() = true
            ```
        """.trimIndent()
        val blocks = MarkdownRichParser.parseBlocks(md)
        assertTrue(blocks[0] is MarkdownRichParser.Block.Heading)
        assertTrue(blocks[1] is MarkdownRichParser.Block.Divider)
        val code = blocks[2] as MarkdownRichParser.Block.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("fun ok() = true", code.code)
    }

    @Test
    fun modelConfigAndInferenceRequestProvideAcceleratedDefaults() {
        val cfg = ModelConfig(modelId = "qwen3", modelPath = "/tmp/qwen.gguf")
        assertTrue(cfg.flashAttention)
        assertTrue(cfg.kvQuantQ8)
        assertEquals(4096, cfg.contextLength)

        val req = InferenceRequest(prompt = "Hello")
        assertEquals(0.05f, req.minP, 0.0001f)
    }
}
