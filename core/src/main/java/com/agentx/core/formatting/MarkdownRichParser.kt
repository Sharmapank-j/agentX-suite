package com.agentx.core.formatting

/**
 * Shared pure-Kotlin rich Markdown, LaTeX math symbol, syntax highlighting token,
 * clickable link, and Canvas Artifact parser used across :app and :medical.
 */
object MarkdownRichParser {

    sealed class Block {
        data class Heading(val level: Int, val text: String) : Block()
        data class CodeBlock(val language: String, val code: String) : Block()
        data class Blockquote(val text: String) : Block()
        data class Table(val headers: List<String>, val rows: List<List<String>>) : Block()
        data class BulletList(val items: List<String>) : Block()
        data class NumberedList(val items: List<Pair<Int, String>>) : Block()
        data object Divider : Block()
        data class Paragraph(val text: String) : Block()
    }

    enum class SyntaxTokenKind {
        PLAIN, KEYWORD, STRING, COMMENT, NUMBER
    }

    data class SyntaxToken(
        val text: String,
        val kind: SyntaxTokenKind
    )

    data class ParsedArtifact(
        val id: String,
        val title: String,
        val language: String,
        val content: String,
        val isHtmlPreviewable: Boolean
    )

    private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.+)$")
    private val TABLE_SEP_REGEX = Regex("^\\|?[\\s:\\-|]+\\|?$")
    private val NUMBERED_LIST_REGEX = Regex("^(\\d+)[.)]\\s+(.+)$")
    private val INLINE_PAREN_MATH_REGEX = Regex("\\\\\\((.+?)\\\\\\)")
    private val DISPLAY_DOLLAR_MATH_REGEX = Regex("\\$\\$(.+?)\\$\\$")
    private val INLINE_DOLLAR_MATH_REGEX = Regex("(?<!\\\\)\\$([^$\\n]+?)\\$")
    private val FRAC_REGEX = Regex("\\\\frac\\{([^}]*)\\}\\{([^}]*)\\}")
    private val SUPERSCRIPT_REGEX = Regex("\\^\\{([^}]+)\\}")
    private val SUBSCRIPT_REGEX = Regex("_\\{([^}]+)\\}")
    private val CODE_TOKEN_REGEX = Regex(
        "(//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/)|" +
            "(\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*')|" +
            "(\\b\\d+(?:\\.\\d+)?\\b)|" +
            "(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"
    )

    private val KEYWORDS = setOf(
        "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum", "return",
        "if", "else", "when", "for", "while", "try", "catch", "finally", "import", "package",
        "suspend", "private", "public", "internal", "override", "const", "true", "false", "null",
        "def", "async", "await", "lambda", "from", "with", "as", "yield", "None", "True", "False",
        "function", "let", "export", "default", "switch", "case", "break", "continue", "new",
        "SELECT", "FROM", "WHERE", "JOIN", "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE", "ORDER", "BY"
    )

    private val LATEX_SYMBOLS = listOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ε", "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ",
        "\\pi" to "π", "\\sigma" to "σ", "\\phi" to "φ", "\\omega" to "ω",
        "\\Delta" to "Δ", "\\Sigma" to "Σ", "\\Omega" to "Ω",
        "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\sqrt" to "√",
        "\\infty" to "∞", "\\partial" to "∂", "\\nabla" to "∇",
        "\\leq" to "≤", "\\geq" to "≥", "\\neq" to "≠", "\\approx" to "≈",
        "\\equiv" to "≡", "\\pm" to "±", "\\times" to "×", "\\div" to "÷",
        "\\cdot" to "·", "\\rightarrow" to "→", "\\leftarrow" to "←", "\\Rightarrow" to "⇒",
        "\\degree" to "°", "\\%" to "%"
    )

    private val SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', 'n' to 'ⁿ', 'i' to 'ⁱ'
    )

    private val SUBSCRIPTS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋'
    )

    fun parseBlocks(markdown: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val lines = markdown.replace("\r\n", "\n").split("\n")
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                i++
                blocks.add(Block.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // Display math block $$...$$
            if (trimmed.startsWith("$$")) {
                val mathLines = mutableListOf<String>()
                if (trimmed.endsWith("$$") && trimmed.length > 4) {
                    mathLines.add(trimmed.removePrefix("$$").removeSuffix("$$").trim())
                    i++
                } else {
                    mathLines.add(trimmed.removePrefix("$$").trim())
                    i++
                    while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                        mathLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) {
                        mathLines.add(lines[i].trim().removeSuffix("$$").trim())
                        i++
                    }
                }
                blocks.add(Block.Blockquote(formatLatexMath(mathLines.joinToString(" ").trim())))
                continue
            }

            // Horizontal divider
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                blocks.add(Block.Divider)
                i++
                continue
            }

            // Headings (#..####)
            val headingMatch = HEADING_REGEX.find(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val text = headingMatch.groupValues[2].trim()
                blocks.add(Block.Heading(level, text))
                i++
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(Block.Blockquote(quoteLines.joinToString("\n")))
                continue
            }

            // Markdown Table
            if (trimmed.startsWith("|") && i + 1 < lines.size &&
                lines[i + 1].trim().matches(TABLE_SEP_REGEX)
            ) {
                val headers = trimmed.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val cells = lines[i].trim().split("|").map { it.trim() }.filter { it.isNotEmpty() }
                    if (cells.isNotEmpty()) rows.add(cells)
                    i++
                }
                blocks.add(Block.Table(headers, rows))
                continue
            }

            // Bullet list
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ")) {
                        items.add(t.drop(2).trim())
                        i++
                    } else break
                }
                blocks.add(Block.BulletList(items))
                continue
            }

            // Numbered list
            if (NUMBERED_LIST_REGEX.matches(trimmed)) {
                val items = mutableListOf<Pair<Int, String>>()
                while (i < lines.size) {
                    val m = NUMBERED_LIST_REGEX.find(lines[i].trim())
                    if (m != null) {
                        items.add((m.groupValues[1].toIntOrNull() ?: 1) to m.groupValues[2].trim())
                        i++
                    } else break
                }
                blocks.add(Block.NumberedList(items))
                continue
            }

            // Paragraph
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isEmpty() || t.startsWith("```") || t.startsWith("#") ||
                    t.startsWith(">") || t.startsWith("- ") || t.startsWith("* ") ||
                    t.startsWith("• ") || t == "---" || t == "***" || t == "___" ||
                    t.startsWith("$$") || NUMBERED_LIST_REGEX.matches(t) ||
                    (t.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().contains("---"))
                ) break
                paraLines.add(lines[i])
                i++
            }
            blocks.add(Block.Paragraph(paraLines.joinToString("\n")))
        }
        return blocks
    }

    /**
     * Converts common LaTeX commands (`\alpha`, `\frac{a}{b}`, `x^{2}`, `H_{2}O`) into
     * readable Unicode math symbols while stripping `$` / `\(...\)` delimiters.
     */
    fun formatLatexMath(raw: String): String {
        var out = raw
            .replace(INLINE_PAREN_MATH_REGEX) { it.groupValues[1] }
            .replace(DISPLAY_DOLLAR_MATH_REGEX) { it.groupValues[1] }
            .replace(INLINE_DOLLAR_MATH_REGEX) { it.groupValues[1] }

        // \frac{a}{b} -> (a)/(b)
        out = out.replace(FRAC_REGEX) { m ->
            "${m.groupValues[1]}/${m.groupValues[2]}"
        }
        for ((cmd, sym) in LATEX_SYMBOLS) {
            out = out.replace(cmd, sym)
        }
        out = out.replace(SUPERSCRIPT_REGEX) { m ->
            m.groupValues[1].map { SUPERSCRIPTS[it] ?: it }.joinToString("")
        }
        out = out.replace(SUBSCRIPT_REGEX) { m ->
            m.groupValues[1].map { SUBSCRIPTS[it] ?: it }.joinToString("")
        }
        return out
    }

    /**
     * Tokenizes source code into lightweight syntax-highlight spans.
     */
    fun tokenizeCode(code: String): List<SyntaxToken> {
        val tokens = mutableListOf<SyntaxToken>()
        var cursor = 0
        for (match in CODE_TOKEN_REGEX.findAll(code)) {
            if (match.range.first > cursor) {
                tokens.add(SyntaxToken(code.substring(cursor, match.range.first), SyntaxTokenKind.PLAIN))
            }
            val value = match.value
            val kind = when {
                match.groups[1] != null -> SyntaxTokenKind.COMMENT
                match.groups[2] != null -> SyntaxTokenKind.STRING
                match.groups[5] != null -> SyntaxTokenKind.NUMBER
                value in KEYWORDS -> SyntaxTokenKind.KEYWORD
                else -> SyntaxTokenKind.PLAIN
            }
            tokens.add(SyntaxToken(value, kind))
            cursor = match.range.last + 1
        }
        if (cursor < code.length) {
            tokens.add(SyntaxToken(code.substring(cursor), SyntaxTokenKind.PLAIN))
        }
        return tokens
    }

    /**
     * Extracts substantial code/HTML/Markdown artifacts suitable for opening in the Canvas viewer.
     */
    fun extractArtifacts(markdown: String): List<ParsedArtifact> {
        val blocks = parseBlocks(markdown)
        val artifacts = mutableListOf<ParsedArtifact>()
        var idx = 1
        for (block in blocks) {
            if (block is Block.CodeBlock) {
                val lang = block.language.lowercase().ifBlank { "text" }
                val lineCount = block.code.lines().size
                val isHtml = lang in setOf("html", "svg", "htm") || block.code.contains("<html", ignoreCase = true)
                if (isHtml || lineCount >= 8 || block.code.length >= 280) {
                    artifacts.add(
                        ParsedArtifact(
                            id = "artifact_${idx++}",
                            title = "${lang.uppercase()} Artifact",
                            language = lang,
                            content = block.code,
                            isHtmlPreviewable = isHtml
                        )
                    )
                }
            }
        }
        return artifacts
    }
}
