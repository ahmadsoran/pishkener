package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.tr

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class BulletItem(val indentLevel: Int, val bullet: String, val text: String) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val sem = com.pishkener.app.ui.theme.LocalPishkenerColors.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val codeBgColor = sem.codeBackground
    val codeHeaderBg = sem.codeHeaderBackground
    val inlineCodeBg = sem.inlineCodeBackground
    val codeTextColor = sem.codeText

    SelectionContainer {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val headingStyle = when (block.level) {
                            1 -> style.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                            2 -> style.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
                            3 -> style.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
                            else -> style.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = parseInlineMarkdown(block.text, primaryColor, inlineCodeBg),
                            style = headingStyle,
                            color = color
                        )
                    }

                    is MarkdownBlock.CodeBlock -> {
                        var copied by androidx.compose.runtime.remember(block.code) { androidx.compose.runtime.mutableStateOf(false) }
                        androidx.compose.runtime.LaunchedEffect(copied) {
                            if (copied) {
                                kotlinx.coroutines.delay(1500)
                                copied = false
                            }
                        }
                        LtrContent {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(codeBgColor)
                                    .border(0.75.dp, sem.hairline, RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(codeHeaderBg)
                                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = block.language.ifBlank { tr("markdown.default_code_lang") }.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    androidx.compose.material3.IconButton(
                                        onClick = {
                                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(block.code))
                                            copied = true
                                        },
                                        modifier = Modifier.height(24.dp).width(28.dp)
                                    ) {
                                        androidx.compose.material3.Icon(
                                            imageVector = if (copied) androidx.compose.material.icons.Icons.Rounded.Check
                                            else androidx.compose.material.icons.Icons.Rounded.ContentCopy,
                                            contentDescription = tr("markdown.copy_code"),
                                            tint = if (copied) sem.live else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.height(14.dp).width(14.dp)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = block.code,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = codeTextColor
                                    )
                                }
                            }
                        }
                    }

                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = block.bullet,
                                style = style.copy(fontWeight = FontWeight.Bold),
                                color = primaryColor,
                                modifier = Modifier.widthIn(min = 18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = parseInlineMarkdown(
                                    text = block.text,
                                    primaryColor = primaryColor,
                                    inlineCodeBg = inlineCodeBg
                                ),
                                style = style,
                                color = color,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.BlockQuote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                                .background(primaryColor.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(primaryColor)
                            )
                            Text(
                                text = parseInlineMarkdown(
                                    text = block.text,
                                    primaryColor = primaryColor,
                                    inlineCodeBg = inlineCodeBg
                                ),
                                style = style.copy(fontStyle = FontStyle.Italic),
                                color = color.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    is MarkdownBlock.Table -> {
                        MarkdownTableView(
                            headers = block.headers,
                            rows = block.rows,
                            textColor = color,
                            primaryColor = primaryColor,
                            inlineCodeBg = inlineCodeBg
                        )
                    }

                    is MarkdownBlock.Divider -> {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        )
                    }

                    is MarkdownBlock.Paragraph -> {
                        Text(
                            text = parseInlineMarkdown(
                                text = block.text,
                                primaryColor = primaryColor,
                                inlineCodeBg = inlineCodeBg
                            ),
                            style = style,
                            color = color
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableView(
    headers: List<String>,
    rows: List<List<String>>,
    textColor: Color,
    primaryColor: Color,
    inlineCodeBg: Color
) {
    val scrollState = rememberScrollState()
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
    ) {
        // Header Row
        if (headers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .background(Color(0xFF182238))
                    .padding(vertical = 6.dp, horizontal = 8.dp)
            ) {
                headers.forEach { header ->
                    Text(
                        text = parseInlineMarkdown(header, primaryColor, inlineCodeBg),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor,
                        modifier = Modifier
                            .widthIn(min = 90.dp, max = 220.dp)
                            .padding(horizontal = 6.dp)
                    )
                }
            }
            HorizontalDivider(color = borderColor)
        }

        // Data Rows
        rows.forEachIndexed { idx, row ->
            Row(
                modifier = Modifier
                    .background(if (idx % 2 == 0) Color(0xFF0E1525) else Color(0xFF131C30))
                    .padding(vertical = 6.dp, horizontal = 8.dp)
            ) {
                val colCount = maxOf(headers.size, row.size)
                for (c in 0 until colCount) {
                    val cellText = row.getOrNull(c) ?: ""
                    Text(
                        text = parseInlineMarkdown(cellText, primaryColor, inlineCodeBg),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = textColor,
                        modifier = Modifier
                            .widthIn(min = 90.dp, max = 220.dp)
                            .padding(horizontal = 6.dp)
                    )
                }
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(color = borderColor.copy(alpha = 0.25f))
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    if (raw.isBlank()) return emptyList()
    val lines = raw.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MarkdownBlock>()

    var i = 0
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            val joined = paragraphBuffer.joinToString("\n").trim()
            if (joined.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(joined))
            }
            paragraphBuffer.clear()
        }
    }

    val numberedListRegex = Regex("""^(\s*)(\d+[.)])\s+(.*)$""")
    val bulletListRegex = Regex("""^(\s*)([-*+•])\s+(.*)$""")
    val headingRegex = Regex("""^\s*(#{1,6})\s+(.*)$""")
    val dividerRegex = Regex("""^\s*([-*_])\1{2,}\s*$""")
    val tableSepRegex = Regex("""^\s*\|?(\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?\s*$""")

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // 1. Fenced code block
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
            i++ // skip closing ```
            continue
        }

        // 2. Blank line flushes paragraph
        if (trimmed.isEmpty()) {
            flushParagraph()
            i++
            continue
        }

        // 3. Horizontal rule
        if (dividerRegex.matches(trimmed)) {
            flushParagraph()
            blocks.add(MarkdownBlock.Divider)
            i++
            continue
        }

        // 4. Heading (# to ######)
        val headingMatch = headingRegex.find(line)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length
            val title = headingMatch.groupValues[2].trim().trimEnd('#').trim()
            blocks.add(MarkdownBlock.Heading(level, title))
            i++
            continue
        }

        // 5. Markdown Table (current line has | and next line is separator |---|)
        if (trimmed.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1])) {
            flushParagraph()
            val headers = parseTableCells(trimmed)
            i += 2 // skip header and separator row
            val tableRows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                if (!tableSepRegex.matches(lines[i])) {
                    tableRows.add(parseTableCells(lines[i].trim()))
                }
                i++
            }
            blocks.add(MarkdownBlock.Table(headers = headers, rows = tableRows))
            continue
        }

        // 6. Blockquote (> ...)
        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MarkdownBlock.BlockQuote(quoteLines.joinToString("\n")))
            continue
        }

        // 7. Unordered Bullet List (- , * , + , • )
        val bulletMatch = bulletListRegex.find(line)
        if (bulletMatch != null) {
            flushParagraph()
            val indentSpaces = bulletMatch.groupValues[1].length
            val indentLevel = (indentSpaces / 2).coerceIn(0, 4)
            val content = bulletMatch.groupValues[3]
            val bulletSymbol = if (indentLevel == 0) "•" else "◦"
            blocks.add(MarkdownBlock.BulletItem(indentLevel, bulletSymbol, content))
            i++
            continue
        }

        // 8. Ordered Numbered List (1. , 2. )
        val numMatch = numberedListRegex.find(line)
        if (numMatch != null) {
            flushParagraph()
            val indentSpaces = numMatch.groupValues[1].length
            val indentLevel = (indentSpaces / 2).coerceIn(0, 4)
            val numPrefix = numMatch.groupValues[2]
            val content = numMatch.groupValues[3]
            blocks.add(MarkdownBlock.BulletItem(indentLevel, numPrefix, content))
            i++
            continue
        }

        // 9. Regular paragraph line
        paragraphBuffer.add(line)
        i++
    }

    flushParagraph()
    return blocks
}

private fun parseTableCells(rowLine: String): List<String> {
    val stripped = rowLine.trim().removePrefix("|").removeSuffix("|")
    return stripped.split("|").map { it.trim() }
}

private val inlineTokenRegex = Regex(
    """(`[^`]+`)|(\*\*\*[^*]+\*\*\*)|(___[^_]+___)|(\*\*[^*]+\*\*)|(__[^_]+__)|(~~[^~]+~~)|(\*[^*\n]+\*)|(\[[^\]]+\]\([^)]+\))"""
)

private fun parseInlineMarkdown(
    text: String,
    primaryColor: Color,
    inlineCodeBg: Color
): AnnotatedString {
    return buildAnnotatedString {
        var lastIndex = 0
        for (match in inlineTokenRegex.findAll(text)) {
            if (match.range.first > lastIndex) {
                append(text.substring(lastIndex, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                    val code = token.substring(1, token.length - 1)
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg,
                            color = Color(0xFF7DD3FC),
                            fontWeight = FontWeight.Medium
                        )
                    )
                    append(" $code ")
                    pop()
                }
                (token.startsWith("***") && token.endsWith("***")) ||
                    (token.startsWith("___") && token.endsWith("___")) -> {
                    val inner = token.substring(3, token.length - 3)
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                    append(inner)
                    pop()
                }
                (token.startsWith("**") && token.endsWith("**")) ||
                    (token.startsWith("__") && token.endsWith("__")) -> {
                    val inner = token.substring(2, token.length - 2)
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(inner)
                    pop()
                }
                token.startsWith("~~") && token.endsWith("~~") -> {
                    val inner = token.substring(2, token.length - 2)
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(inner)
                    pop()
                }
                token.startsWith("*") && token.endsWith("*") && token.length >= 2 -> {
                    val inner = token.substring(1, token.length - 1)
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(inner)
                    pop()
                }
                token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                    val closeBracket = token.indexOf("](")
                    val label = token.substring(1, closeBracket)
                    val url = token.substring(closeBracket + 2, token.length - 1)
                    pushStringAnnotation(tag = "URL", annotation = url)
                    pushStyle(
                        SpanStyle(
                            color = primaryColor,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                    append(label)
                    pop()
                    pop()
                }
                else -> append(token)
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < text.length) {
            append(text.substring(lastIndex))
        }
    }
}

