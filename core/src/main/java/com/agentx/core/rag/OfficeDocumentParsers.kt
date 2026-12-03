package com.agentx.core.rag

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-Kotlin/JDK-compatible DOCX parser reading `word/document.xml` from an OOXML zip archive.
 */
class DocxDocumentParser : DocumentParser {
    override val supportedType: SupportedDocumentType = SupportedDocumentType.DOCX

    override suspend fun parse(inputStream: InputStream, metadata: DocumentMetadata): String {
        val docXmlBytes = extractZipEntry(inputStream, "word/document.xml") ?: return ""
        val doc = parseXmlSafe(docXmlBytes) ?: return ""
        val paragraphs = doc.getElementsByTagName("w:p")
        val sb = StringBuilder()
        for (i in 0 until paragraphs.length) {
            val pNode = paragraphs.item(i)
            val textBuilder = StringBuilder()
            collectDocxText(pNode, textBuilder)
            val line = textBuilder.toString().trim()
            if (line.isNotEmpty()) {
                sb.appendLine(line)
            }
        }
        return sb.toString().trim()
    }

    private fun collectDocxText(node: org.w3c.dom.Node, out: StringBuilder) {
        val name = node.nodeName
        if (name == "w:t" || name.endsWith(":t")) {
            out.append(node.textContent ?: "")
            return
        }
        if (name == "w:tab" || name.endsWith(":tab")) {
            out.append('\t')
            return
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectDocxText(children.item(i), out)
        }
    }
}

/**
 * Pure-Kotlin/JDK-compatible XLSX parser reading `xl/sharedStrings.xml` and `xl/worksheets/sheet*.xml`.
 */
class XlsxDocumentParser : DocumentParser {
    override val supportedType: SupportedDocumentType = SupportedDocumentType.XLSX

    override suspend fun parse(inputStream: InputStream, metadata: DocumentMetadata): String {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory &&
                    (entry.name == "xl/sharedStrings.xml" ||
                        (entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml")))
                ) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetNames = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") }
            .sorted()
        if (sheetNames.isEmpty()) return ""

        val out = StringBuilder()
        for (sheetPath in sheetNames) {
            val doc = entries[sheetPath]?.let { parseXmlSafe(it) } ?: continue
            val sheetLabel = sheetPath.substringAfterLast('/').removeSuffix(".xml")
            out.appendLine("## $sheetLabel")
            val rows = doc.getElementsByTagName("row")
            for (r in 0 until rows.length) {
                val rowEl = rows.item(r) as? org.w3c.dom.Element ?: continue
                val cells = rowEl.getElementsByTagName("c")
                val rowValues = mutableListOf<String>()
                for (c in 0 until cells.length) {
                    val cellEl = cells.item(c) as? org.w3c.dom.Element ?: continue
                    val cellType = cellEl.getAttribute("t")
                    val vNodes = cellEl.getElementsByTagName("v")
                    val rawVal = if (vNodes.length > 0) vNodes.item(0).textContent?.trim().orEmpty() else ""
                    val value = when (cellType) {
                        "s" -> rawVal.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) } ?: rawVal
                        "inlineStr" -> {
                            val tNodes = cellEl.getElementsByTagName("t")
                            if (tNodes.length > 0) tNodes.item(0).textContent?.trim().orEmpty() else rawVal
                        }
                        else -> rawVal
                    }
                    if (value.isNotBlank()) rowValues.add(value)
                }
                if (rowValues.isNotEmpty()) {
                    out.appendLine(rowValues.joinToString(" | "))
                }
            }
            out.appendLine()
        }
        return out.toString().trim()
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val doc = parseXmlSafe(bytes) ?: return emptyList()
        val siNodes = doc.getElementsByTagName("si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            list.add(siNodes.item(i).textContent?.trim().orEmpty())
        }
        return list
    }
}

internal fun extractZipEntry(inputStream: InputStream, targetPath: String): ByteArray? {
    ZipInputStream(inputStream).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && entry.name == targetPath) {
                return zis.readBytes()
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return null
}

internal fun parseXmlSafe(bytes: ByteArray): org.w3c.dom.Document? {
    return try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    } catch (_: Throwable) {
        null
    }
}
