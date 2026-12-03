package com.agentx.core

import com.agentx.core.inference.model.ExecutionMode
import com.agentx.core.inference.model.ExtendedModelConfig
import com.agentx.core.inference.model.GenerationProfile
import com.agentx.core.inference.model.ModelInfo
import com.agentx.core.inference.model.OutputFormat
import com.agentx.core.inference.model.ProfilePreset
import com.agentx.core.inference.util.JsonGrammarBuilder
import com.agentx.core.rag.DocumentMetadata
import com.agentx.core.rag.PdfDocumentParser
import com.agentx.core.rag.RagEngine
import com.agentx.core.rag.SupportedDocumentType
import com.agentx.core.voice.VoiceController
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class SuiteEnhancementCoreTests {

    @Test
    fun modelInfoDefaultsToAutoGpuOffload() {
        val info = ModelInfo(id = "qwen3", name = "Qwen 3")
        assertEquals(-1, info.gpuLayers)
        assertTrue(info.flashAttention)
        assertTrue(info.kvQuantQ8)
    }

    @Test
    fun pdfParserExtractsPlainAndFlateCompressedStreams() = runTest {
        val contentOp = "BT /F1 12 Tf 72 720 Td [(Acute) -250 (Kidney) -250 (Injury)] TJ T* (Stage 2 creatinine criteria) Tj ET"
        val deflater = Deflater()
        deflater.setInput(contentOp.toByteArray(Charsets.ISO_8859_1))
        deflater.finish()
        val compressedOut = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            compressedOut.write(buf, 0, n)
        }
        deflater.end()

        val pdfHeader = "%PDF-1.4\n1 0 obj\n<< /Length ${compressedOut.size()} /Filter /FlateDecode >>\nstream\n"
        val pdfFooter = "\nendstream\nendobj\n%%EOF"
        val fullPdf = pdfHeader.toByteArray(Charsets.ISO_8859_1) + compressedOut.toByteArray() + pdfFooter.toByteArray(Charsets.ISO_8859_1)

        val rag = RagEngine()
        val chunks = rag.ingestDocument(
            inputStream = ByteArrayInputStream(fullPdf),
            metadata = DocumentMetadata(
                fileName = "kdigo_aki.pdf",
                fileSizeBytes = fullPdf.size.toLong(),
                type = SupportedDocumentType.PDF,
                sha256Hash = "testsha"
            )
        )
        assertTrue(chunks.isNotEmpty())
        val citations = rag.retrieveRelevant("Acute Kidney Injury criteria", topK = 2)
        assertTrue(citations.isNotEmpty())
        assertEquals("kdigo_aki.pdf", citations.first().fileName)
        assertTrue(citations.first().textSnippet.contains("Acute Kidney Injury"))
    }

    @Test
    fun pdfParserHandlesUncompressedStreamsCleanly() {
        val rawPdf = """
            %PDF-1.3
            1 0 obj << /Length 48 >>
            stream
            BT /F1 11 Tf 10 700 Td (Hello \(AgentX\) PDF) Tj ET
            endstream
            endobj
        """.trimIndent().toByteArray(Charsets.ISO_8859_1)
        val text = PdfDocumentParser().extractText(rawPdf)
        assertTrue(text.contains("Hello (AgentX) PDF"))
    }

    @Test
    fun jsonGrammarBuilderGeneratesValidGbnfAndBindsToProfile() {
        val schema = """
            {
              "type": "object",
              "required": ["triage", "confidence"],
              "properties": {
                "triage": {"type": "string", "enum": ["EMERGENT", "URGENT", "ROUTINE"]},
                "confidence": {"type": "integer"}
              }
            }
        """.trimIndent()
        val gbnf = JsonGrammarBuilder.fromJsonSchema(schema)
        assertTrue(gbnf.contains("root ::="))
        assertTrue(gbnf.contains("EMERGENT"))
        assertTrue(gbnf.contains("integer"))

        val profile = GenerationProfile.BALANCED.copy(
            preset = ProfilePreset.PRECISE,
            outputFormat = OutputFormat.JSON_SCHEMA,
            jsonSchema = schema
        )
        val req = profile.toGenerationRequest("Classify symptom", executionMode = ExecutionMode.LOCAL)
        assertNotNull(req.grammar)
        assertTrue(req.grammar!!.contains("triage"))

        val fallbackGrammar = JsonGrammarBuilder.fromJsonSchema("not valid json")
        assertTrue(fallbackGrammar.contains("root   ::= object"))

        val ext = ExtendedModelConfig(outputFormat = OutputFormat.JSON)
        assertNotNull(ext.toGrammar())
    }

    @Test
    fun voiceStripMarkdownRemovesThinkAndFormattingTokens() {
        val raw = "<think>internal chain of thought</think>**Summary:** `eGFR` is 64 mL/min.\n```kotlin\nval x = 1\n```"
        val spoken = VoiceController.stripMarkdownForSpeech(raw)
        assertFalse(spoken.contains("internal chain"))
        assertFalse(spoken.contains("```"))
        assertTrue(spoken.contains("Summary: eGFR is 64 mL/min."))
    }
}
