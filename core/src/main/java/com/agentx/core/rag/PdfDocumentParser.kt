package com.agentx.core.rag

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Pure-JVM/Android lightweight PDF text extractor for offline RAG ingestion.
 * Supports uncompressed content streams as well as `/FlateDecode` zlib-compressed
 * page streams and standard `Tj` / `TJ` / `'` / `"` text operators inside `BT..ET` blocks.
 */
class PdfDocumentParser : DocumentParser {
    override val supportedType: SupportedDocumentType = SupportedDocumentType.PDF

    override suspend fun parse(inputStream: InputStream, metadata: DocumentMetadata): String {
        val pdfBytes = inputStream.readBytes()
        if (pdfBytes.isEmpty()) return ""
        return extractText(pdfBytes)
    }

    fun extractText(pdfBytes: ByteArray): String {
        val rawLatin = String(pdfBytes, StandardCharsets.ISO_8859_1)
        val extracted = StringBuilder()

        // 1. Inspect every stream..endstream object (relying on preceding dictionary hints when present).
        var searchIdx = 0
        while (true) {
            val streamTag = rawLatin.indexOf("stream", searchIdx)
            if (streamTag < 0) break

            // Guard against dictionary keys like "/Substream" by checking separator before "stream"
            val beforeOk = streamTag == 0 || rawLatin[streamTag - 1].isWhitespace() || rawLatin[streamTag - 1] in charArrayOf('>', ']')
            val afterIdx = streamTag + "stream".length
            val afterOk = afterIdx < rawLatin.length && (rawLatin[afterIdx] == '\r' || rawLatin[afterIdx] == '\n')
            if (!beforeOk || !afterOk) {
                searchIdx = afterIdx
                continue
            }

            var dataStart = afterIdx
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\r') dataStart++
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\n') dataStart++

            val endStreamIdx = rawLatin.indexOf("endstream", dataStart)
            if (endStreamIdx < 0) break

            var dataEnd = endStreamIdx
            while (dataEnd > dataStart && (pdfBytes[dataEnd - 1] == '\n'.code.toByte() || pdfBytes[dataEnd - 1] == '\r'.code.toByte())) {
                dataEnd--
            }

            val dictLookbackStart = (streamTag - 512).coerceAtLeast(0)
            val dictHeader = rawLatin.substring(dictLookbackStart, streamTag)
            val isFlate = dictHeader.contains("/FlateDecode", ignoreCase = true)
            val isImageOrBinaryXObj = dictHeader.contains("/Subtype /Image", ignoreCase = true) ||
                dictHeader.contains("/Subtype/Image", ignoreCase = true) ||
                dictHeader.contains("/DCTDecode", ignoreCase = true) ||
                dictHeader.contains("/JPXDecode", ignoreCase = true)

            if (!isImageOrBinaryXObj && dataEnd > dataStart) {
                val slice = pdfBytes.copyOfRange(dataStart, dataEnd)
                val decodedStream = if (isFlate) {
                    inflateBytes(slice)
                } else {
                    slice
                }
                if (decodedStream != null && decodedStream.isNotEmpty()) {
                    val streamText = String(decodedStream, StandardCharsets.ISO_8859_1)
                    val opsText = extractOperatorsFromContentStream(streamText)
                    if (opsText.isNotBlank()) {
                        if (extracted.isNotEmpty()) extracted.append('\n')
                        extracted.append(opsText)
                    }
                }
            }

            searchIdx = endStreamIdx + "endstream".length
        }

        // 2. Some generators embed BT..ET blocks outside standard Flate streams or without wrapping clean CRLF.
        if (extracted.isBlank()) {
            val direct = extractOperatorsFromContentStream(rawLatin)
            if (direct.isNotBlank()) {
                extracted.append(direct)
            }
        }

        return extracted.toString()
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun inflateBytes(data: ByteArray): ByteArray? {
        for (nowrap in booleanArrayOf(false, true)) {
            val inflater = Inflater(nowrap)
            try {
                inflater.setInput(data)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count > 0) {
                        out.write(buf, 0, count)
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    } else {
                        break
                    }
                }
                val res = out.toByteArray()
                if (res.isNotEmpty()) return res
            } catch (_: Throwable) {
                // Retry with alternate header mode
            } finally {
                inflater.end()
            }
        }
        return null
    }

    private fun extractOperatorsFromContentStream(stream: String): String {
        val sb = StringBuilder()
        val len = stream.length
        var i = 0
        while (i < len) {
            val bt = findKeyword(stream, "BT", i)
            if (bt < 0) break
            val et = findKeyword(stream, "ET", bt + 2)
            val blockEnd = if (et > bt) et else len
            parseTextBlock(stream, bt + 2, blockEnd, sb)
            if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
            i = if (et > bt) et + 2 else len
        }
        return sb.toString().trim()
    }

    private fun findKeyword(text: String, keyword: String, start: Int): Int {
        var idx = text.indexOf(keyword, start)
        while (idx >= 0) {
            val beforeOk = idx == 0 || text[idx - 1].isWhitespace()
            val afterPos = idx + keyword.length
            val afterOk = afterPos >= text.length || text[afterPos].isWhitespace()
            if (beforeOk && afterOk) return idx
            idx = text.indexOf(keyword, idx + keyword.length)
        }
        return -1
    }

    private fun parseTextBlock(stream: String, start: Int, end: Int, out: StringBuilder) {
        var i = start
        val pendingStrings = mutableListOf<String>()

        while (i < end) {
            when (val c = stream[i]) {
                '(' -> {
                    val parsed = readLiteralString(stream, i, end)
                    pendingStrings.add(parsed.text)
                    i = parsed.nextIndex
                }
                '<' -> {
                    if (i + 1 < end && stream[i + 1] == '<') {
                        i += 2
                    } else {
                        val parsed = readHexString(stream, i, end)
                        pendingStrings.add(parsed.text)
                        i = parsed.nextIndex
                    }
                }
                '[' -> {
                    val arrParsed = readArrayStrings(stream, i, end)
                    pendingStrings.add(arrParsed.text)
                    i = arrParsed.nextIndex
                }
                'T' -> {
                    if (i + 1 < end && (stream[i + 1] == 'j' || stream[i + 1] == 'J')) {
                        if (pendingStrings.isNotEmpty()) {
                            out.append(pendingStrings.joinToString(""))
                            pendingStrings.clear()
                        }
                        i += 2
                    } else if (i + 1 < end && (stream[i + 1] == 'd' || stream[i + 1] == 'D' || stream[i + 1] == '*')) {
                        if (out.isNotEmpty() && out.last() != '\n' && out.last() != ' ') {
                            out.append(' ')
                        }
                        pendingStrings.clear()
                        i += 2
                    } else {
                        i++
                    }
                }
                '\'', '"' -> {
                    if (pendingStrings.isNotEmpty()) {
                        out.append('\n')
                        out.append(pendingStrings.last())
                        pendingStrings.clear()
                    }
                    i++
                }
                '%' -> {
                    while (i < end && stream[i] != '\n' && stream[i] != '\r') i++
                }
                else -> i++
            }
        }
    }

    private data class ParseResult(val text: String, val nextIndex: Int)

    private fun readLiteralString(s: String, start: Int, limit: Int): ParseResult {
        val sb = StringBuilder()
        var i = start + 1
        var depth = 1
        while (i < limit && depth > 0) {
            val c = s[i]
            if (c == '\\' && i + 1 < limit) {
                val next = s[i + 1]
                when (next) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'b' -> { sb.append('\b'); i += 2 }
                    'f' -> { sb.append(' '); i += 2 }
                    '(', ')', '\\' -> { sb.append(next); i += 2 }
                    '\r' -> { i += if (i + 2 < limit && s[i + 2] == '\n') 3 else 2 }
                    '\n' -> { i += 2 }
                    in '0'..'7' -> {
                        var octEnd = i + 2
                        while (octEnd < limit && octEnd < i + 4 && s[octEnd] in '0'..'7') octEnd++
                        val code = s.substring(i + 1, octEnd).toIntOrNull(8) ?: 32
                        if (code >= 32 || code == 10 || code == 9) sb.append(code.toChar())
                        i = octEnd
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else if (c == '(') {
                depth++
                sb.append(c)
                i++
            } else if (c == ')') {
                depth--
                if (depth > 0) sb.append(c)
                i++
            } else {
                sb.append(c)
                i++
            }
        }
        return ParseResult(sb.toString(), i)
    }

    private fun readHexString(s: String, start: Int, limit: Int): ParseResult {
        val endIdx = s.indexOf('>', start + 1).let { if (it in 0 until limit) it else limit }
        val hex = buildString {
            for (k in (start + 1) until endIdx) {
                val ch = s[k]
                if (!ch.isWhitespace()) append(ch)
            }
        }
        val evenHex = if (hex.length % 2 == 1) "${hex}0" else hex
        val bytes = ByteArray(evenHex.length / 2)
        for (k in bytes.indices) {
            bytes[k] = (evenHex.substring(k * 2, k * 2 + 2).toIntOrNull(16) ?: 0x20).toByte()
        }
        val text = if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            StandardCharsets.UTF_16BE.decode(ByteBuffer.wrap(bytes, 2, bytes.size - 2)).toString()
        } else {
            String(bytes, StandardCharsets.ISO_8859_1).filter { it.code >= 32 || it == '\n' || it == '\t' }
        }
        return ParseResult(text, if (endIdx < limit) endIdx + 1 else limit)
    }

    private fun readArrayStrings(s: String, start: Int, limit: Int): ParseResult {
        val sb = StringBuilder()
        var i = start + 1
        while (i < limit && s[i] != ']') {
            when (val ch = s[i]) {
                '(' -> {
                    val res = readLiteralString(s, i, limit)
                    sb.append(res.text)
                    i = res.nextIndex
                }
                '<' -> {
                    val res = readHexString(s, i, limit)
                    sb.append(res.text)
                    i = res.nextIndex
                }
                '-', in '0'..'9', '.' -> {
                    val numStart = i
                    while (i < limit && (s[i] == '-' || s[i] in '0'..'9' || s[i] == '.')) i++
                    val num = s.substring(numStart, i).toDoubleOrNull()
                    // In PDF TJ arrays, negative kerning offsets <= -120 represent inter-word spacing.
                    if (num != null && num <= -120.0 && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                        sb.append(' ')
                    }
                }
                else -> i++
            }
        }
        if (i < limit && s[i] == ']') i++
        return ParseResult(sb.toString(), i)
    }
}
