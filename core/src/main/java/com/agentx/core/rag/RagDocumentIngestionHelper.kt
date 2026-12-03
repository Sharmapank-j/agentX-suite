package com.agentx.core.rag

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.security.MessageDigest

/** Summary of a document parsed and indexed into an on-device [RagEngine]. */
data class IngestedDocumentResult(
    val documentId: String,
    val fileName: String,
    val chunkCount: Int,
    val documentType: SupportedDocumentType
)

/**
 * Shared Android SAF / document ingestion and citation formatting utilities used across
 * all AgentX apps to avoid duplicating URI resolution, type detection, and citation rendering.
 */
object RagDocumentIngestionHelper {

    suspend fun ingestUri(
        context: Context,
        uri: Uri,
        ragEngine: RagEngine,
        embedder: (suspend (String) -> FloatArray?)? = null
    ): Result<IngestedDocumentResult> = runCatching {
        val resolver = context.contentResolver
        val displayName = resolveDisplayName(context, uri)
        val docType = inferDocumentType(displayName, resolver.getType(uri))
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read document stream from storage URI.")
        require(bytes.isNotEmpty()) { "Selected document \"$displayName\" is empty." }

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

        val metadata = DocumentMetadata(
            fileName = displayName,
            fileSizeBytes = bytes.size.toLong(),
            type = docType,
            sha256Hash = sha256
        )
        val chunks = ragEngine.ingestDocument(
            inputStream = bytes.inputStream(),
            metadata = metadata,
            chunkSize = 220,
            overlap = 32,
            embedder = embedder
        )
        require(chunks.isNotEmpty()) {
            "No readable text could be extracted from \"$displayName\"."
        }
        IngestedDocumentResult(
            documentId = metadata.id,
            fileName = displayName,
            chunkCount = chunks.size,
            documentType = docType
        )
    }

    fun formatCitationFooter(citations: List<DocumentCitation>): String {
        if (citations.isEmpty()) return ""
        val lines = citations
            .mapIndexed { index, citation ->
                "- [${index + 1}] ${citation.fileName} (${(citation.similarityScore * 100).toInt().coerceIn(0, 100)}% match)"
            }
            .distinct()
        return "\n\n---\n**Sources Cited:**\n" + lines.joinToString("\n")
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        } catch (_: Throwable) {}
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "document.txt" } ?: "document.txt"
    }

    private fun inferDocumentType(fileName: String, mimeType: String?): SupportedDocumentType {
        val lowerName = fileName.lowercase()
        val lowerMime = mimeType.orEmpty().lowercase()
        return when {
            lowerName.endsWith(".pdf") || lowerMime.contains("pdf") -> SupportedDocumentType.PDF
            lowerName.endsWith(".docx") || lowerMime.contains("wordprocessingml") -> SupportedDocumentType.DOCX
            lowerName.endsWith(".xlsx") || lowerMime.contains("spreadsheetml") -> SupportedDocumentType.XLSX
            lowerName.endsWith(".md") || lowerName.endsWith(".markdown") || lowerMime.contains("markdown") -> SupportedDocumentType.MARKDOWN
            lowerName.endsWith(".csv") || lowerMime.contains("csv") -> SupportedDocumentType.CSV
            lowerName.endsWith(".html") || lowerName.endsWith(".htm") || lowerMime.contains("html") -> SupportedDocumentType.HTML
            else -> SupportedDocumentType.TXT
        }
    }
}
