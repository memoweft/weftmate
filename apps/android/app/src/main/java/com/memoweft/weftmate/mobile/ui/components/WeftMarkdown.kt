package com.memoweft.weftmate.mobile.ui.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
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
import com.memoweft.weftmate.mobile.DesignTokens
import com.memoweft.weftmate.mobile.R
import com.memoweft.weftmate.mobile.ui.theme.LocalWeftFontSize

@Immutable
sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class ListItem(val marker: String, val depth: Int, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Code(val language: String, val code: String, val closed: Boolean) : MarkdownBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

private val fenceRegex = Regex("^\\s*(```|~~~)\\s*([\\w+#.-]*)")
private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
private val ruleRegex = Regex("^(-{3,}|\\*{3,}|_{3,})$")
private val listItemRegex = Regex("^(\\s*)([-*+]|\\d{1,3}[.)])\\s+(.*)$")
private val tableDividerRegex = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$")

private fun splitTableCells(line: String) =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

fun parseMarkdownBlocks(text: String): List<MarkdownBlock> {
    val lines = text.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MarkdownBlock.Paragraph(paragraph.joinToString("\n"))
            paragraph.clear()
        }
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        val fence = fenceRegex.find(line)
        val item = listItemRegex.find(line)
        when {
            fence != null -> {
                flushParagraph()
                val mark = fence.groupValues[1]
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(mark)) {
                    body += lines[i++]
                }
                blocks += MarkdownBlock.Code(fence.groupValues[2], body.joinToString("\n"), i < lines.size)
            }
            trimmed.isEmpty() -> flushParagraph()
            headingRegex.matches(trimmed) -> {
                flushParagraph()
                headingRegex.find(trimmed)!!.let {
                    blocks += MarkdownBlock.Heading(it.groupValues[1].length, it.groupValues[2])
                }
            }
            ruleRegex.matches(trimmed) -> {
                flushParagraph()
                blocks += MarkdownBlock.Rule
            }
            '|' in trimmed && i + 1 < lines.size && tableDividerRegex.matches(lines[i + 1].trim()) -> {
                flushParagraph()
                val header = splitTableCells(trimmed)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) {
                    val cells = splitTableCells(lines[i++])
                    rows += List(header.size) { col -> cells.getOrElse(col) { "" } }
                }
                blocks += MarkdownBlock.Table(header, rows)
                continue
            }
            item != null -> {
                flushParagraph()
                val marker = item.groupValues[2]
                blocks += MarkdownBlock.ListItem(
                    marker = if (marker[0].isDigit()) marker else "•",
                    depth = (item.groupValues[1].length / 2).coerceAtMost(3),
                    text = item.groupValues[3],
                )
            }
            trimmed.startsWith('>') -> {
                flushParagraph()
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith('>')) {
                    quote += lines[i++].trim().removePrefix(">").trimStart()
                }
                blocks += MarkdownBlock.Quote(quote.joinToString("\n"))
                continue
            }
            else -> paragraph += line
        }
        i++
    }
    flushParagraph()
    return blocks
}

private val inlineRegex = Regex(
    "\\*\\*(.+?)\\*\\*|__(.+?)__|~~(.+?)~~|`([^`]+)`|\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)" +
        "|(?<![\\w*])\\*(?![\\s*])(.+?)(?<![\\s*])\\*(?![\\w*])|(?<![\\w_])_(?![\\s_])(.+?)(?<![\\s_])_(?![\\w_])",
)

fun renderInlineMarkdown(text: String, codeStyle: SpanStyle, linkStyle: TextLinkStyles): AnnotatedString =
    buildAnnotatedString {
        var last = 0
        for (match in inlineRegex.findAll(text)) {
            append(text.substring(last, match.range.first))
            val g = match.groups
            when {
                g[1] != null || g[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(renderInlineMarkdown((g[1] ?: g[2])!!.value, codeStyle, linkStyle))
                }
                g[3] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(renderInlineMarkdown(g[3]!!.value, codeStyle, linkStyle))
                }
                g[4] != null -> withStyle(codeStyle) { append(" ${g[4]!!.value} ") }
                g[5] != null -> withLink(LinkAnnotation.Url(g[6]!!.value, linkStyle)) { append(g[5]!!.value) }
                else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(renderInlineMarkdown((g[7] ?: g[8])!!.value, codeStyle, linkStyle))
                }
            }
            last = match.range.last + 1
        }
        append(text.substring(last))
    }

@Composable
fun WeftMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    onCopyCode: ((String) -> Unit)? = null,
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val reading = LocalWeftFontSize.current
    val codeSize = (reading - 2f).coerceAtLeast(12f)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            MarkdownBlockItem(block, reading, codeSize, onCopyCode)
        }
    }
}

@Composable
private fun MarkdownBlockItem(
    block: MarkdownBlock,
    reading: Float,
    codeSize: Float,
    onCopyCode: ((String) -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val codeSpan = remember(reading, scheme.surfaceVariant) {
        SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = (reading * DesignTokens.fontRelativeInlineCode).sp,
            background = scheme.surfaceVariant,
        )
    }
    val linkSpan = remember(scheme.secondary) {
        TextLinkStyles(SpanStyle(color = scheme.secondary, textDecoration = TextDecoration.Underline))
    }
    val lineHeight = (reading * 1.6f).sp
    val cardShape = remember { RoundedCornerShape(12.dp) }

    when (block) {
        is MarkdownBlock.Paragraph -> {
            val annotated = remember(block.text, codeSpan, linkSpan) {
                renderInlineMarkdown(block.text, codeSpan, linkSpan)
            }
            Text(
                text = annotated,
                fontSize = reading.sp,
                lineHeight = lineHeight,
                color = scheme.onSurface,
            )
        }

        is MarkdownBlock.Heading -> {
            val annotated = remember(block.text, codeSpan, linkSpan) {
                renderInlineMarkdown(block.text, codeSpan, linkSpan)
            }
            Text(
                text = annotated,
                modifier = Modifier.padding(top = 6.dp),
                fontSize = (reading * when (block.level) {
                    1 -> 1.45f
                    2 -> 1.25f
                    else -> 1.1f
                }).sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
        }

        is MarkdownBlock.ListItem -> {
            val annotated = remember(block.text, codeSpan, linkSpan) {
                renderInlineMarkdown(block.text, codeSpan, linkSpan)
            }
            Row(Modifier.padding(start = (block.depth * 14).dp)) {
                Text(
                    text = block.marker,
                    modifier = Modifier.widthIn(min = 20.dp),
                    fontSize = reading.sp,
                    lineHeight = lineHeight,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = annotated,
                    fontSize = reading.sp,
                    lineHeight = lineHeight,
                    color = scheme.onSurface,
                )
            }
        }

        is MarkdownBlock.Quote -> {
            val annotated = remember(block.text, codeSpan, linkSpan) {
                renderInlineMarkdown(block.text, codeSpan, linkSpan)
            }
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(
                    Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(scheme.outline, RoundedCornerShape(4.dp)),
                )
                Text(
                    text = annotated,
                    modifier = Modifier.padding(start = 12.dp),
                    fontSize = reading.sp,
                    lineHeight = lineHeight,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        is MarkdownBlock.Code -> Column(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(scheme.surfaceVariant)
                .border(1.dp, scheme.outlineVariant, cardShape),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = block.language.ifBlank { "代码" },
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
                if (onCopyCode != null) {
                    IconButton(onClick = { onCopyCode(block.code) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.wm_copy),
                            contentDescription = "复制代码",
                            modifier = Modifier.size(15.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Spacer(Modifier.height(28.dp))
                }
            }
            Text(
                text = block.code,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                fontFamily = FontFamily.Monospace,
                fontSize = codeSize.sp,
                lineHeight = (codeSize * 1.5f).sp,
                softWrap = false,
                color = scheme.onSurface,
            )
        }

        is MarkdownBlock.Table -> {
            val size = reading * 0.9f
            val colWidths = remember(block, size) {
                block.header.indices.map { col ->
                    val cells = listOf(block.header[col]) + block.rows.map { it.getOrElse(col) { "" } }
                    val maxEms = cells.maxOfOrNull { cell ->
                        cell.sumOf { ch -> if (ch.code > 0x2E80) 1.05 else 0.60 }
                    } ?: 4.0
                    (maxEms * size).toInt().coerceIn(72, 220) + 28
                }
            }
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Column(Modifier.clip(cardShape).border(1.dp, scheme.outlineVariant, cardShape)) {
                    (listOf(block.header) + block.rows).forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = scheme.outlineVariant)
                        Row(Modifier.background(if (idx == 0) scheme.surfaceVariant else scheme.surface)) {
                            row.forEachIndexed { col, cell ->
                                Text(
                                    text = renderInlineMarkdown(cell, codeSpan, linkSpan),
                                    modifier = Modifier
                                        .width(colWidths.getOrElse(col) { 100 }.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    fontSize = size.sp,
                                    fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }

        MarkdownBlock.Rule -> HorizontalDivider(color = scheme.outlineVariant)
    }
}
