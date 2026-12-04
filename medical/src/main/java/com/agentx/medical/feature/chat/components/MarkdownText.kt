package com.agentx.medical.feature.chat.components

import android.content.Intent
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.agentx.core.formatting.MarkdownRichParser
import kotlinx.coroutines.delay

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val blocks = remember(markdown) { MarkdownRichParser.parseBlocks(markdown) }
    val linkColor = MaterialTheme.colorScheme.primary
    var activeArtifact by remember { mutableStateOf<MarkdownRichParser.ParsedArtifact?>(null) }

    Column(modifier = modifier) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownRichParser.Block.Heading -> {
                    val typography = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Text(
                        text = parseFormattedInline(block.text, linkColor),
                        style = typography.copy(fontWeight = FontWeight.Bold, color = textColor),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                is MarkdownRichParser.Block.Paragraph -> {
                    Text(
                        text = parseFormattedInline(block.text, linkColor),
                        style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                is MarkdownRichParser.Block.BulletList -> {
                    block.items.forEach { item ->
                        Row(modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = parseFormattedInline(item, linkColor),
                                style = MaterialTheme.typography.bodyMedium.copy(color = textColor)
                            )
                        }
                    }
                }
                is MarkdownRichParser.Block.NumberedList -> {
                    block.items.forEach { (num, item) ->
                        Row(modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)) {
                            Text(
                                text = "$num. ",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            Text(
                                text = parseFormattedInline(item, linkColor),
                                style = MaterialTheme.typography.bodyMedium.copy(color = textColor)
                            )
                        }
                    }
                }
                is MarkdownRichParser.Block.Blockquote -> {
                    MarkdownBlockquote(quoteText = block.text, textColor = textColor, linkColor = linkColor)
                }
                is MarkdownRichParser.Block.CodeBlock -> {
                    val lang = block.language.lowercase().ifBlank { "code" }
                    val isCanvasEligible = lang in setOf("html", "svg", "htm", "json", "md", "markdown") ||
                        block.code.lines().size >= 8 || block.code.length >= 240
                    CodeBlockCard(
                        code = block.code,
                        language = lang,
                        onOpenCanvas = if (isCanvasEligible) {
                            {
                                activeArtifact = MarkdownRichParser.ParsedArtifact(
                                    id = "canvas_${block.code.hashCode()}",
                                    title = "${lang.uppercase()} Canvas",
                                    language = lang,
                                    content = block.code,
                                    isHtmlPreviewable = lang in setOf("html", "svg", "htm") ||
                                        block.code.contains("<html", ignoreCase = true)
                                )
                            }
                        } else null
                    )
                }
                is MarkdownRichParser.Block.Table -> {
                    MarkdownTable(headers = block.headers, dataRows = block.rows, textColor = textColor, linkColor = linkColor)
                }
                MarkdownRichParser.Block.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }
    }

    activeArtifact?.let { artifact ->
        ArtifactCanvasSheet(
            artifact = artifact,
            onDismiss = { activeArtifact = null }
        )
    }
}

@Composable
fun MarkdownBlockquote(
    quoteText: String,
    textColor: Color,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(bgColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(24.dp)
                .background(borderColor, RoundedCornerShape(2.dp))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = parseFormattedInline(quoteText, linkColor),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontStyle = FontStyle.Italic,
                color = textColor
            )
        )
    }
}

@Composable
fun MarkdownTable(
    headers: List<String>,
    dataRows: List<List<String>>,
    textColor: Color,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    if (headers.isEmpty() && dataRows.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .horizontalScroll(rememberScrollState())
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            if (headers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    headers.forEach { header ->
                        Text(
                            text = parseFormattedInline(header, linkColor),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.width(110.dp)
                        )
                    }
                }
            }

            dataRows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    row.forEach { cell ->
                        Text(
                            text = parseFormattedInline(cell, linkColor),
                            style = MaterialTheme.typography.bodySmall.copy(color = textColor),
                            modifier = Modifier.width(110.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CodeBlockCard(
    code: String,
    language: String = "code",
    onOpenCanvas: (() -> Unit)? = null
) {
    val clipboardManager = LocalClipboardManager.current
    var isCopied by remember { mutableStateOf(false) }

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2000)
            isCopied = false
        }
    }

    val highlightedCode = remember(code) { buildSyntaxHighlightedCode(code) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = language.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onOpenCanvas != null) {
                    IconButton(
                        onClick = onOpenCanvas,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in Canvas",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (isCopied) {
                    Text(
                        text = "Copied",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(code))
                        isCopied = true
                    },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (isCopied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .horizontalScroll(rememberScrollState())
        ) {
            Text(
                text = highlightedCode,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtifactCanvasSheet(
    artifact: MarkdownRichParser.ParsedArtifact,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showPreview by remember(artifact.id) { mutableStateOf(artifact.isHtmlPreviewable) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 640.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = artifact.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (artifact.isHtmlPreviewable) {
                        FilterChip(
                            selected = showPreview,
                            onClick = { showPreview = !showPreview },
                            label = { Text(if (showPreview) "Preview" else "Code", fontSize = 11.sp) }
                        )
                    }
                    IconButton(onClick = { clipboard.setText(AnnotatedString(artifact.content)) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Artifact")
                    }
                    IconButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, artifact.content)
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Export ${artifact.language}"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Export Artifact")
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            if (showPreview && artifact.isHtmlPreviewable) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            loadDataWithBaseURL(null, artifact.content, "text/html", "UTF-8", null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = buildSyntaxHighlightedCode(artifact.content),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun buildSyntaxHighlightedCode(code: String): AnnotatedString = buildAnnotatedString {
    for (token in MarkdownRichParser.tokenizeCode(code)) {
        val style = when (token.kind) {
            MarkdownRichParser.SyntaxTokenKind.KEYWORD -> SpanStyle(color = Color(0xFF818CF8), fontWeight = FontWeight.SemiBold)
            MarkdownRichParser.SyntaxTokenKind.STRING -> SpanStyle(color = Color(0xFF34D399))
            MarkdownRichParser.SyntaxTokenKind.COMMENT -> SpanStyle(color = Color(0xFF94A3B8), fontStyle = FontStyle.Italic)
            MarkdownRichParser.SyntaxTokenKind.NUMBER -> SpanStyle(color = Color(0xFFF59E0B))
            MarkdownRichParser.SyntaxTokenKind.PLAIN -> SpanStyle()
        }
        withStyle(style) { append(token.text) }
    }
}

private fun parseFormattedInline(rawText: String, linkColor: Color): AnnotatedString {
    val text = MarkdownRichParser.formatLatexMath(rawText)
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("[", i) -> {
                    val closeBracket = text.indexOf("](", i + 1)
                    val closeParen = if (closeBracket != -1) text.indexOf(")", closeBracket + 2) else -1
                    if (closeBracket != -1 && closeParen != -1) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen)
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                )
                            ) { append(label) }
                            i = closeParen + 1
                            continue
                        }
                    }
                    append(text[i])
                    i++
                }
                text.startsWith("https://", i) || text.startsWith("http://", i) -> {
                    var end = i
                    while (end < text.length && !text[end].isWhitespace() && text[end] !in charArrayOf(')', ']', ',')) {
                        end++
                    }
                    val url = text.substring(i, end)
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) { append(url) }
                    i = end
                }
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text.startsWith("`", i) -> {
                    val end = text.indexOf("`", i + 1)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = Color(0x33888888)
                            )
                        ) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text.startsWith("*", i) -> {
                    val end = text.indexOf("*", i + 1)
                    if (end != -1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
