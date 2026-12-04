package com.agentx.core.rag

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class DiskVectorSnapshot(
    val documentNames: Map<String, String> = emptyMap(),
    val chunks: List<DocumentChunk> = emptyList()
)

/**
 * Persistent [VectorStore] backed by an atomic JSON snapshot file on disk so uploaded
 * documents and embeddings survive app restarts.
 */
class DiskBackedVectorStore(
    private val snapshotFile: File
) : VectorStore {
    private val delegate = InMemoryVectorStore()
    private val docNames = linkedMapOf<String, String>()
    private val allChunks = linkedMapOf<String, MutableList<DocumentChunk>>()
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    init {
        loadSync()
    }

    fun getDocumentNames(): Map<String, String> = synchronized(docNames) { docNames.toMap() }

    fun getDocumentStats(): Map<String, Pair<Int, Int>> = delegate.getDocumentStats()

    suspend fun registerDocumentName(documentId: String, fileName: String) {
        mutex.withLock {
            synchronized(docNames) { docNames[documentId] = fileName }
            persistLocked()
        }
    }

    override suspend fun insertChunks(chunks: List<DocumentChunk>) {
        if (chunks.isEmpty()) return
        mutex.withLock {
            delegate.insertChunks(chunks)
            for (chunk in chunks) {
                allChunks.getOrPut(chunk.documentId) { mutableListOf() }.add(chunk)
            }
            persistLocked()
        }
    }

    override suspend fun searchSimilar(
        queryEmbedding: FloatArray,
        topK: Int,
        threshold: Float
    ): List<DocumentCitation> = delegate.searchSimilar(queryEmbedding, topK, threshold)

    override suspend fun searchLexical(query: String, topK: Int): List<DocumentCitation> =
        delegate.searchLexical(query, topK, 0.1f)

    override suspend fun deleteDocument(documentId: String) {
        mutex.withLock {
            delegate.deleteDocument(documentId)
            allChunks.remove(documentId)
            synchronized(docNames) { docNames.remove(documentId) }
            persistLocked()
        }
    }

    override suspend fun clear() = clearAll()

    override suspend fun getChunkCount(): Int = delegate.getChunkCount()

    suspend fun clearAll() {
        mutex.withLock {
            delegate.clear()
            allChunks.clear()
            synchronized(docNames) { docNames.clear() }
            persistLocked()
        }
    }

    private fun loadSync() {
        if (!snapshotFile.exists() || snapshotFile.length() == 0L) return
        try {
            val raw = snapshotFile.readText()
            val snapshot = json.decodeFromString(DiskVectorSnapshot.serializer(), raw)
            synchronized(docNames) {
                docNames.clear()
                docNames.putAll(snapshot.documentNames)
            }
            allChunks.clear()
            for (chunk in snapshot.chunks) {
                allChunks.getOrPut(chunk.documentId) { mutableListOf() }.add(chunk)
            }
            if (snapshot.chunks.isNotEmpty()) {
                kotlinx.coroutines.runBlocking {
                    delegate.insertChunks(snapshot.chunks)
                }
            }
        } catch (_: Throwable) {
            // Corrupt cache should never crash app startup
        }
    }

    private fun persistLocked() {
        try {
            snapshotFile.parentFile?.mkdirs()
            val snapshot = DiskVectorSnapshot(
                documentNames = synchronized(docNames) { docNames.toMap() },
                chunks = allChunks.values.flatten()
            )
            val tmp = File(snapshotFile.parentFile, "${snapshotFile.name}.tmp")
            tmp.writeText(json.encodeToString(DiskVectorSnapshot.serializer(), snapshot))
            if (!tmp.renameTo(snapshotFile)) {
                snapshotFile.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Throwable) {
            // Non-fatal persistence failure
        }
    }
}
