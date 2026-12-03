package com.agentx.core

import com.agentx.core.agent.orchestrator.ReActToolLoop
import com.agentx.core.agent.orchestrator.ReActToolSpec
import com.agentx.core.agent.tools.web.WebPageReader
import com.agentx.core.agent.tools.web.WebSearchTool
import com.agentx.core.formatting.MarkdownRichParser
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryPersistenceBridge
import com.agentx.core.memory.MemoryType
import com.agentx.core.rag.DiskBackedVectorStore
import com.agentx.core.rag.DocumentMetadata
import com.agentx.core.rag.DocxDocumentParser
import com.agentx.core.rag.RagEngine
import com.agentx.core.rag.SupportedDocumentType
import com.agentx.core.rag.XlsxDocumentParser
import com.agentx.core.security.EncryptedBackupCodec
import com.agentx.core.voice.VoiceController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SuiteEnhancementsWaveTest {

    @Test
    fun `MemoryPersistenceBridge hydrates and persists memories`() = runBlocking {
        val backing = linkedMapOf<String, MemoryEntry>()
        val bridge = object : MemoryPersistenceBridge {
            override suspend fun loadAll(): List<MemoryEntry> = backing.values.toList()
            override suspend fun save(entry: MemoryEntry) { backing[entry.id] = entry }
            override suspend fun delete(id: String) { backing.remove(id) }
            override suspend fun deleteAll() { backing.clear() }
        }
        val manager = DefaultLongTermMemoryManager(persistenceBridge = bridge)
        val entry = MemoryEntry(id = "m1", type = MemoryType.PROFILE, key = "pref", content = "Prefers concise answers")
        manager.store(entry)
        Thread.sleep(100)
        assertTrue(backing.containsKey("m1"))

        val hydrated = DefaultLongTermMemoryManager(persistenceBridge = bridge)
        hydrated.initializeFromStore()
        assertEquals(1, hydrated.getAll().size)
        assertEquals("Prefers concise answers", hydrated.getAll().first().content)
    }

    @Test
    fun `DocxDocumentParser and XlsxDocumentParser extract OOXML text`() = runBlocking {
        val docxBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("word/document.xml"))
                zos.write("""<w:document><w:body><w:p><w:r><w:t>Hello DOCX World</w:t></w:r></w:p></w:body></w:document>""".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val docxText = DocxDocumentParser().parse(
            docxBytes.inputStream(),
            DocumentMetadata(fileName = "test.docx", fileSizeBytes = docxBytes.size.toLong(), type = SupportedDocumentType.DOCX, sha256Hash = "abc")
        )
        assertTrue(docxText.contains("Hello DOCX World"))

        val xlsxBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
                zos.write("""<sst><si><t>Medication</t></si><si><t>Dose</t></si></sst>""".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zos.write("""<worksheet><sheetData><row><c t="s"><v>0</v></c><c t="s"><v>1</v></c></row></sheetData></worksheet>""".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val xlsxText = XlsxDocumentParser().parse(
            xlsxBytes.inputStream(),
            DocumentMetadata(fileName = "meds.xlsx", fileSizeBytes = xlsxBytes.size.toLong(), type = SupportedDocumentType.XLSX, sha256Hash = "def")
        )
        assertTrue(xlsxText.contains("Medication | Dose"))
    }

    @Test
    fun `DiskBackedVectorStore persists chunks across RagEngine instances`() = runBlocking {
        val tempFile = Files.createTempFile("rag_test", ".json").toFile()
        try {
            val store1 = DiskBackedVectorStore(tempFile)
            val rag1 = RagEngine(vectorStore = store1)
            rag1.ingestText("Metformin is first-line therapy for type 2 diabetes.", documentId = "doc_dm2", fileName = "guidelines.txt")

            val store2 = DiskBackedVectorStore(tempFile)
            val rag2 = RagEngine(vectorStore = store2)
            assertEquals(1, rag2.indexedDocuments.size)
            val hits = rag2.retrieveRelevant("diabetes therapy", topK = 2)
            assertTrue(hits.isNotEmpty())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `MarkdownRichParser formats latex, syntax tokens, and extracts artifacts`() {
        val math = MarkdownRichParser.formatLatexMath("$$\\alpha + \\beta \\leq \\sqrt{x^{2}}$$")
        assertTrue(math.contains("α"))
        assertTrue(math.contains("β"))
        assertTrue(math.contains("≤"))
        assertTrue(math.contains("√"))

        val tokens = MarkdownRichParser.tokenizeCode("fun hello() = \"world\"")
        assertTrue(tokens.any { it.kind == MarkdownRichParser.SyntaxTokenKind.KEYWORD && it.text == "fun" })
        assertTrue(tokens.any { it.kind == MarkdownRichParser.SyntaxTokenKind.STRING && it.text == "\"world\"" })

        val artifacts = MarkdownRichParser.extractArtifacts("```html\n<html><body>Hi</body></html>\n```")
        assertEquals(1, artifacts.size)
        assertTrue(artifacts.first().isHtmlPreviewable)
    }

    @Test
    fun `EncryptedBackupCodec round-trips AES-GCM archive`() {
        val secret = """{"chats":["test"],"memories":["m1"]}"""
        val encrypted = EncryptedBackupCodec.encrypt(secret, "strong-passphrase-42")
        val decrypted = EncryptedBackupCodec.decrypt(encrypted, "strong-passphrase-42")
        assertEquals(secret, decrypted)
    }

    @Test
    fun `WebSearchTool and ReActToolLoop execute deterministically`() = runBlocking {
        val sampleHtml = """
            <a class="result__a" href="https://example.org/doc">Clinical Reference</a>
            <a class="result__snippet">Evidence-based summary</a>
        """.trimIndent()
        val parsed = WebSearchTool.parseDuckDuckGoHtml(sampleHtml)
        assertEquals(1, parsed.size)
        assertEquals("Clinical Reference", parsed.first().title)

        val readable = WebPageReader.extractReadableText("<html><script>bad()</script><body><p>Clean Text</p></body></html>")
        assertEquals("Clean Text", readable)

        var stepCount = 0
        val result = ReActToolLoop.run(
            userPrompt = "What is 6 * 7?",
            systemPrompt = "Assistant",
            tools = listOf(ReActToolSpec("tool_math_calc", "Math", "{}")),
            executeTool = { toolId, _ ->
                assertEquals("tool_math_calc", toolId)
                "42"
            },
            generateOnce = { _, _ ->
                stepCount++
                if (stepCount == 1) """TOOL_CALL: {"tool": "tool_math_calc", "args": {"expression": "6 * 7"}}"""
                else "The answer is 42."
            }
        )
        assertEquals(1, result.steps.size)
        assertEquals("The answer is 42.", result.finalAnswer)
        assertNotNull(ReActToolLoop.parseToolCall("""<tool_call>{"name":"tool_datetime","arguments":{}}</tool_call>"""))
    }

    @Test
    fun `VoiceController extracts completed sentences for streaming TTS`() {
        val (sentences, nextCursor) = VoiceController.extractCompletedSentences("Hello world. How are you? Almost", 0)
        assertEquals(listOf("Hello world.", "How are you?"), sentences)
        assertTrue(nextCursor < "Hello world. How are you? Almost".length)
    }

    @Test
    fun `UserProfile generates deterministic basic, professional, and medical memory entries`() {
        val profile = com.agentx.core.profile.UserProfile(
            fullName = "Asha Patel",
            preferredName = "Dr. Patel",
            ageOrDob = "32",
            occupationOrRole = "Attending",
            specialtyOrDomain = "Cardiology",
            bloodType = "O+",
            allergies = "Penicillin",
            isOnboardingCompleted = true
        )
        val entries = profile.toMemoryEntries()
        assertEquals(3, entries.size)
        assertTrue(entries.any { it.id == "profile_basic" && it.content.contains("Dr. Patel") })
        assertTrue(entries.any { it.id == "profile_professional" && it.content.contains("Cardiology") })
        assertTrue(entries.any { it.id == "profile_medical" && it.content.contains("Penicillin") })
    }
}
