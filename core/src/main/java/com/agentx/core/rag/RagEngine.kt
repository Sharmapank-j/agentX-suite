package com.agentx.core.rag

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.PriorityQueue
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Concrete implementations for Document Intelligence & RAG Subsystem
 * specified in Section F of the Master Architecture.
 */

class PlainTextDocumentParser(
    override val supportedType: SupportedDocumentType
) : DocumentParser {
    override suspend fun parse(inputStream: InputStream, metadata: DocumentMetadata): String {
        return BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            val content = reader.readText()
            when (metadata.type) {
                SupportedDocumentType.HTML -> stripHtmlTags(content)
                else -> content
            }
        }
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(SCRIPT_REGEX, "")
            .replace(STYLE_REGEX, "")
            .replace(TAG_REGEX, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private companion object {
        val SCRIPT_REGEX = Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE)
        val STYLE_REGEX = Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE)
        val TAG_REGEX = Regex("<[^>]+>")
        val WHITESPACE_REGEX = Regex("\\s+")
    }
}

/**
 * High-performance, offline on-device Vector & BM25 Lexical Store.
 * Precomputes FloatArray embeddings, L2 norms, and inverted term frequencies on insert for
 * sub-millisecond cosine similarity + BM25 lexical search over thousands of chunks.
 */
class InMemoryVectorStore(
    private val maxCapacity: Int = 2000
) : VectorStore {

    private class IndexedChunk(
        val chunk: DocumentChunk,
        val embArray: FloatArray?,
        val embNorm: Float,
        val textLower: String,
        val termFreqs: Map<String, Int>,
        val wordCount: Int
    )

    private val lock = Any()
    private val chunkMap = LinkedHashMap<String, IndexedChunk>()
    private val docIdToChunkIds = mutableMapOf<String, MutableSet<String>>()
    private val docFreqs = mutableMapOf<String, Int>()
    private var totalIndexedWords: Long = 0L

    override suspend fun insertChunks(chunks: List<DocumentChunk>): Unit = synchronized(lock) {
        for (chunk in chunks) {
            removeChunkInternal(chunk.id)

            val embArr = chunk.embedding?.let { list ->
                if (list.isEmpty()) null else FloatArray(list.size) { idx -> list[idx] }
            }
            val embNorm = if (embArr != null) {
                var sumSq = 0.0
                for (v in embArr) sumSq += v.toDouble() * v.toDouble()
                sqrt(sumSq).toFloat()
            } else 0f

            val textLower = chunk.text.lowercase()
            val freqs = HashMap<String, Int>()
            var count = 0
            tokenizeIndexed(textLower) { tok ->
                count++
                freqs[tok] = (freqs[tok] ?: 0) + 1
            }
            for (uniqueTok in freqs.keys) {
                docFreqs[uniqueTok] = (docFreqs[uniqueTok] ?: 0) + 1
            }
            totalIndexedWords += count

            chunkMap[chunk.id] = IndexedChunk(
                chunk = chunk,
                embArray = embArr,
                embNorm = embNorm,
                textLower = textLower,
                termFreqs = freqs,
                wordCount = count.coerceAtLeast(1)
            )
            docIdToChunkIds.getOrPut(chunk.documentId) { mutableSetOf() }.add(chunk.id)
        }

        if (chunkMap.size > maxCapacity) {
            val excess = chunkMap.size - maxCapacity
            val oldestKeys = chunkMap.keys.take(excess).toList()
            for (key in oldestKeys) {
                removeChunkInternal(key)
            }
        }
    }

    override suspend fun searchSimilar(
        queryEmbedding: FloatArray,
        topK: Int,
        threshold: Float
    ): List<DocumentCitation> = synchronized(lock) {
        if (chunkMap.isEmpty() || topK <= 0) return emptyList()

        var qNormSq = 0.0
        for (v in queryEmbedding) qNormSq += v.toDouble() * v.toDouble()
        val queryNorm = sqrt(qNormSq).toFloat()
        if (queryNorm <= 1e-6f) return emptyList()

        val heap = PriorityQueue<Pair<DocumentChunk, Float>>(topK + 1, compareBy { it.second })

        for (entry in chunkMap.values) {
            val emb = entry.embArray ?: continue
            if (emb.size != queryEmbedding.size || entry.embNorm <= 1e-6f) continue
            val similarity = dotProduct(queryEmbedding, emb) / (queryNorm * entry.embNorm)
            val clamped = similarity.coerceIn(-1.0f, 1.0f)
            if (clamped >= threshold) {
                heap.offer(entry.chunk to clamped)
                if (heap.size > topK) heap.poll()
            }
        }

        val ordered = mutableListOf<Pair<DocumentChunk, Float>>()
        while (heap.isNotEmpty()) {
            heap.poll()?.let { ordered.add(it) }
        }
        ordered.reverse()

        return ordered.map { (chunk, score) ->
            DocumentCitation(
                documentId = chunk.documentId,
                fileName = chunk.documentId,
                chunkId = chunk.id,
                textSnippet = chunk.text.take(280),
                pageNumber = chunk.pageNumber,
                similarityScore = score
            )
        }
    }

    override suspend fun searchLexical(query: String, topK: Int): List<DocumentCitation> =
        searchLexical(query = query, topK = topK, minScore = 0.1f)

    /**
     * Word-boundary aware BM25 + exact-phrase lexical retrieval with stopword filtering
     * and preservation of short technical/clinical tokens (e.g. "bp", "o2", "ph", "ai", "ui").
     */
    fun searchLexical(
        query: String,
        topK: Int = 5,
        minScore: Float = 0.1f
    ): List<DocumentCitation> = synchronized(lock) {
        if (chunkMap.isEmpty() || topK <= 0) return emptyList()

        val rawTokens = mutableListOf<String>()
        tokenizeIndexed(query.lowercase()) { tok ->
            if (tok.length >= 2) rawTokens.add(tok)
        }
        val queryTokens = rawTokens.filter { it !in STOP_WORDS }.distinct().ifEmpty { rawTokens.distinct() }
        if (queryTokens.isEmpty()) return emptyList()

        val totalDocs = chunkMap.size.toFloat()
        val avgDocLen = (totalIndexedWords.toFloat() / totalDocs).coerceAtLeast(1f)
        val normalizedQuery = query.trim().lowercase()
        val phraseBoostEligible = normalizedQuery.length >= 6 && queryTokens.size >= 2

        val heap = PriorityQueue<Pair<DocumentChunk, Float>>(topK + 1, compareBy { it.second })

        for (entry in chunkMap.values) {
            var matchedCount = 0
            var bm25Sum = 0f
            var maxIdfSum = 0f

            for (token in queryTokens) {
                val df = docFreqs[token] ?: 0
                val idf = ln(1.0 + ((totalDocs - df + 0.5) / (df + 0.5))).toFloat().coerceAtLeast(0.25f)
                maxIdfSum += idf
                val tf = entry.termFreqs[token] ?: 0
                if (tf > 0) {
                    matchedCount++
                    val k1 = 1.5f
                    val b = 0.75f
                    val normLen = entry.wordCount / avgDocLen
                    val tfSat = (tf * (k1 + 1f)) / (tf + k1 * (1f - b + b * normLen))
                    bm25Sum += idf * tfSat
                }
            }

            if (matchedCount > 0) {
                val coverage = matchedCount.toFloat() / queryTokens.size
                val bm25Norm = (bm25Sum / (maxIdfSum * 1.4f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val phraseBonus = if (phraseBoostEligible && entry.textLower.contains(normalizedQuery)) 0.15f else 0f
                val score = (coverage * 0.6f + bm25Norm * 0.4f + phraseBonus).coerceIn(0f, 1f)
                if (score >= minScore) {
                    heap.offer(entry.chunk to score)
                    if (heap.size > topK) heap.poll()
                }
            }
        }

        val ordered = mutableListOf<Pair<DocumentChunk, Float>>()
        while (heap.isNotEmpty()) {
            heap.poll()?.let { ordered.add(it) }
        }
        ordered.reverse()

        return ordered.map { (chunk, score) ->
            DocumentCitation(
                documentId = chunk.documentId,
                fileName = chunk.documentId,
                chunkId = chunk.id,
                textSnippet = chunk.text.take(280),
                pageNumber = chunk.pageNumber,
                similarityScore = score
            )
        }
    }

    override suspend fun deleteDocument(documentId: String): Unit = synchronized(lock) {
        val chunkIds = docIdToChunkIds.remove(documentId)?.toList() ?: return
        for (id in chunkIds) {
            removeChunkInternal(id)
        }
    }

    override suspend fun clear(): Unit = synchronized(lock) {
        chunkMap.clear()
        docIdToChunkIds.clear()
        docFreqs.clear()
        totalIndexedWords = 0L
    }

    override suspend fun getChunkCount(): Int = synchronized(lock) {
        chunkMap.size
    }

    fun getDocumentStats(): Map<String, Pair<Int, Int>> = synchronized(lock) {
        docIdToChunkIds.mapValues { (_, ids) ->
            var tokens = 0
            for (id in ids) {
                tokens += chunkMap[id]?.chunk?.tokenCount ?: 0
            }
            ids.size to tokens
        }
    }

    private fun removeChunkInternal(chunkId: String) {
        val old = chunkMap.remove(chunkId) ?: return
        totalIndexedWords = (totalIndexedWords - old.wordCount).coerceAtLeast(0L)
        docIdToChunkIds[old.chunk.documentId]?.let { set ->
            set.remove(chunkId)
            if (set.isEmpty()) docIdToChunkIds.remove(old.chunk.documentId)
        }
        for (uniqueTok in old.termFreqs.keys) {
            val next = (docFreqs[uniqueTok] ?: 0) - 1
            if (next <= 0) docFreqs.remove(uniqueTok) else docFreqs[uniqueTok] = next
        }
    }

    private fun dotProduct(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0f
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot
    }

    private inline fun tokenizeIndexed(lowerText: String, onToken: (String) -> Unit) {
        var start = -1
        for (i in lowerText.indices) {
            val c = lowerText[i]
            val isAlnum = (c in 'a'..'z') || (c in '0'..'9')
            if (isAlnum) {
                if (start < 0) start = i
            } else if (start >= 0) {
                onToken(lowerText.substring(start, i))
                start = -1
            }
        }
        if (start >= 0) {
            onToken(lowerText.substring(start))
        }
    }

    private companion object {
        val STOP_WORDS = setOf(
            "the", "and", "for", "with", "that", "this", "from", "into", "what", "when", "where",
            "which", "who", "whom", "whose", "why", "how", "are", "was", "were", "been", "being",
            "have", "has", "had", "does", "did", "can", "could", "will", "would", "shall", "should",
            "may", "might", "must", "not", "but", "you", "your", "our", "their", "its", "about",
            "above", "after", "before", "between", "under", "over", "then", "than", "in", "on",
            "at", "by", "of", "to", "is", "it", "as", "or", "an", "be", "do", "no", "so", "if",
            "we", "he", "she", "they"
        )
    }
}

/**
 * End-to-end RAG orchestrator for document parsing, chunking, hybrid contextual retrieval,
 * and reactive document inventory state shared between Settings ("RAG & connections") and Chat.
 */
class RagEngine(
    private val vectorStore: VectorStore = InMemoryVectorStore(),
    private val chunker: DocumentChunker = SlidingWindowChunker()
) {
    private val parsers = mutableMapOf<SupportedDocumentType, DocumentParser>()
    private val docNames = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val docChunkCounts = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()

    private val _documentsFlow = MutableStateFlow<List<RagDocumentSummary>>(emptyList())
    val documentsFlow: StateFlow<List<RagDocumentSummary>> = _documentsFlow.asStateFlow()

    private val _indexedDocumentsFlow = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val indexedDocumentsFlow: StateFlow<List<Pair<String, String>>> = _indexedDocumentsFlow.asStateFlow()

    init {
        // Register default parsers including pure-Kotlin FlateDecode PDF & OOXML DOCX/XLSX extraction
        registerParser(PlainTextDocumentParser(SupportedDocumentType.TXT))
        registerParser(PlainTextDocumentParser(SupportedDocumentType.MARKDOWN))
        registerParser(PlainTextDocumentParser(SupportedDocumentType.CSV))
        registerParser(PlainTextDocumentParser(SupportedDocumentType.HTML))
        registerParser(PdfDocumentParser())
        registerParser(DocxDocumentParser())
        registerParser(XlsxDocumentParser())
        if (vectorStore is DiskBackedVectorStore) {
            docNames.putAll(vectorStore.getDocumentNames())
            docChunkCounts.putAll(vectorStore.getDocumentStats())
        } else if (vectorStore is InMemoryVectorStore) {
            docChunkCounts.putAll(vectorStore.getDocumentStats())
        }
        publishFlows()
    }

    fun registerParser(parser: DocumentParser) {
        parsers[parser.supportedType] = parser
    }

    val indexedDocuments: List<Pair<String, String>>
        get() = docNames.entries.map { it.key to it.value }

    suspend fun removeDocument(documentId: String) {
        docNames.remove(documentId)
        docChunkCounts.remove(documentId)
        vectorStore.deleteDocument(documentId)
        publishFlows()
    }

    suspend fun clearAllDocuments() {
        docNames.clear()
        docChunkCounts.clear()
        vectorStore.clear()
        publishFlows()
    }

    suspend fun ingestDocument(
        inputStream: java.io.InputStream,
        metadata: DocumentMetadata,
        chunkSize: Int = 256,
        overlap: Int = 32,
        embedder: (suspend (String) -> FloatArray?)? = null
    ): List<DocumentChunk> {
        val parser = parsers[metadata.type]
            ?: PlainTextDocumentParser(metadata.type) // fallback to text parser

        val fullText = parser.parse(inputStream, metadata)
        val rawChunks = chunker.chunk(fullText, metadata.id, chunkSize, overlap)
        val chunks = if (embedder != null) {
            rawChunks.map { c ->
                val vec = try { embedder(c.text) } catch (_: Throwable) { null }
                if (vec != null && vec.isNotEmpty()) c.copy(embedding = vec.toList()) else c
            }
        } else {
            rawChunks
        }
        if (chunks.isNotEmpty()) {
            docNames[metadata.id] = metadata.fileName
            docChunkCounts[metadata.id] = chunks.size to chunks.sumOf { it.tokenCount }
            (vectorStore as? DiskBackedVectorStore)?.registerDocumentName(metadata.id, metadata.fileName)
            vectorStore.insertChunks(chunks)
            publishFlows()
        }
        return chunks
    }

    suspend fun ingestText(
        text: String,
        documentId: String,
        chunkSize: Int = 256,
        overlap: Int = 32,
        fileName: String? = null,
        embedder: (suspend (String) -> FloatArray?)? = null
    ): List<DocumentChunk> {
        val rawChunks = chunker.chunk(text, documentId, chunkSize, overlap)
        val chunks = if (embedder != null) {
            rawChunks.map { c ->
                val vec = try { embedder(c.text) } catch (_: Throwable) { null }
                if (vec != null && vec.isNotEmpty()) c.copy(embedding = vec.toList()) else c
            }
        } else {
            rawChunks
        }
        if (chunks.isNotEmpty()) {
            val resolvedName = fileName ?: documentId
            docNames[documentId] = resolvedName
            docChunkCounts[documentId] = chunks.size to chunks.sumOf { it.tokenCount }
            (vectorStore as? DiskBackedVectorStore)?.registerDocumentName(documentId, resolvedName)
            vectorStore.insertChunks(chunks)
            publishFlows()
        }
        return chunks
    }

    suspend fun retrieveRelevant(
        query: String,
        queryEmbedding: FloatArray? = null,
        topK: Int = 3,
        embedder: (suspend (String) -> FloatArray?)? = null
    ): List<DocumentCitation> {
        val resolvedEmbedding = queryEmbedding ?: if (embedder != null) {
            try { embedder(query) } catch (_: Throwable) { null }
        } else null
        val raw = if (resolvedEmbedding != null && resolvedEmbedding.isNotEmpty()) {
            val semanticResults = vectorStore.searchSimilar(resolvedEmbedding, topK, 0.35f)
            if (semanticResults.size >= topK) {
                semanticResults
            } else {
                val lexicalFallback = vectorStore.searchLexical(query, topK)
                (semanticResults + lexicalFallback)
                    .distinctBy { it.chunkId }
                    .take(topK)
            }
        } else {
            vectorStore.searchLexical(query, topK)
        }
        return raw.map { citation ->
            citation.copy(fileName = docNames[citation.documentId] ?: citation.fileName)
        }
    }

    /**
     * Builds an augmented system context block containing retrieved evidence and citations.
     */
    fun formatCitationsForPrompt(citations: List<DocumentCitation>): String {
        if (citations.isEmpty()) return ""
        val sb = StringBuilder("\n--- RETRIEVED KNOWLEDGE BASE CONTEXT ---\n")
        citations.forEachIndexed { index, citation ->
            sb.append("[${index + 1}] Source: ${citation.fileName} (Chunk: ${citation.chunkId.take(6)}, Relevance: ${(citation.similarityScore * 100).toInt()}%)\n")
            sb.append("\"${citation.textSnippet.trim()}\"\n\n")
        }
        sb.append("--- END RETRIEVED CONTEXT ---\n")
        sb.append("Instruct the assistant to cite the above references when answering.")
        return sb.toString()
    }

    private fun publishFlows() {
        _indexedDocumentsFlow.value = docNames.entries.map { it.key to it.value }
        _documentsFlow.value = docNames.entries.map { (id, name) ->
            val stats = docChunkCounts[id] ?: (0 to 0)
            RagDocumentSummary(
                documentId = id,
                fileName = name,
                chunkCount = stats.first,
                totalTokens = stats.second
            )
        }
    }
}
