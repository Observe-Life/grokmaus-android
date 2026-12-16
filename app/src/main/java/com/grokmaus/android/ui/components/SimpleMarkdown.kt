package com.grokmaus.android.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import com.grokmaus.android.ui.theme.MausDimens
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.grokmaus.android.data.WireAttachment

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data class Blockquote(val lines: List<String>) : MdBlock
    data class BulletList(val items: List<MdListItem>) : MdBlock
    data object Divider : MdBlock
    data class Paragraph(val text: String) : MdBlock
}

data class MdListItem(
    val marker: String,
    val text: String,
    val checked: Boolean? = null
)

@Composable
fun SimpleMarkdownText(
    markdown: String,
    textColor: Color,
    isUserBubble: Boolean,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val fontScale = LocalChatFontScale.current.scale
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val fontSize = when (block.level) {
                        1 -> (18.5f * fontScale).sp
                        2 -> (17f * fontScale).sp
                        else -> (15.8f * fontScale).sp
                    }
                    val styled = remember(block.text, textColor, isUserBubble) {
                        parseInlineMarkdown(block.text, textColor, isUserBubble)
                    }
                    Text(
                        text = styled,
                        color = textColor,
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        lineHeight = (fontSize.value + 5f * fontScale).sp
                    )
                }

                is MdBlock.CodeBlock -> {
                    val codeBg = if (isUserBubble) Color(0xFF1F1F24) else Color(0xFFE7E7EC)
                    val headerBg = if (isUserBubble) Color(0xFF2B2B32) else Color(0xFFDDDDE4)
                    val codeInk = if (isUserBubble) Color(0xFFF3F3F6) else Color(0xFF18181D)
                    val mutedInk = if (isUserBubble) Color(0xFFA0A0AA) else Color(0xFF6B6B76)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(codeBg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(headerBg)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = block.language.ifBlank { "code" },
                                color = mutedInk,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(block.code))
                                        Toast.makeText(context, "代码已复制", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制代码",
                                    tint = mutedInk,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制", color = mutedInk, fontSize = 11.sp)
                            }
                        }
                        Text(
                            text = block.code,
                            color = codeInk,
                            fontFamily = FontFamily.Monospace,
                            fontSize = (12.5f * fontScale).sp,
                            lineHeight = (18f * fontScale).sp,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }

                is MdBlock.Table -> {
                    MarkdownTable(
                        table = block,
                        textColor = textColor,
                        isUserBubble = isUserBubble
                    )
                }

                is MdBlock.Blockquote -> {
                    val quoteBg = if (isUserBubble) Color(0xFF1D1D22) else Color(0xFFE8E8EE)
                    val barColor = if (isUserBubble) Color(0xFF71717A) else Color(0xFF8E8E93)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(quoteBg)
                            .padding(end = 10.dp, top = 7.dp, bottom = 7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .padding(start = 2.dp)
                                .background(barColor, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val quoteText = block.lines.joinToString("\n")
                        val styled = remember(quoteText, textColor, isUserBubble) {
                            parseInlineMarkdown(quoteText, textColor.copy(alpha = 0.88f), isUserBubble)
                        }
                        Text(
                            text = styled,
                            color = textColor.copy(alpha = 0.88f),
                            fontSize = (14.5f * fontScale).sp,
                            lineHeight = (20f * fontScale).sp
                        )
                    }
                }

                is MdBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEach { item ->
                            Row(verticalAlignment = Alignment.Top) {
                                if (item.checked != null) {
                                    Icon(
                                        imageVector = if (item.checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                        contentDescription = null,
                                        tint = textColor.copy(alpha = 0.75f),
                                        modifier = Modifier
                                            .padding(top = 2.dp, end = 6.dp)
                                            .size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = item.marker,
                                        color = textColor.copy(alpha = 0.78f),
                                        fontSize = (15f * fontScale).sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(end = 7.dp)
                                    )
                                }
                                val styled = remember(item.text, textColor, isUserBubble) {
                                    parseInlineMarkdown(item.text, textColor, isUserBubble)
                                }
                                Text(
                                    text = styled,
                                    color = textColor,
                                    fontSize = (15f * fontScale).sp,
                                    lineHeight = (21f * fontScale).sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = textColor.copy(alpha = 0.14f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }

                is MdBlock.Paragraph -> {
                    val styled = remember(block.text, textColor, isUserBubble) {
                        parseInlineMarkdown(block.text, textColor, isUserBubble)
                    }
                    Text(
                        text = styled,
                        color = textColor,
                        fontSize = (15.5f * fontScale).sp,
                        lineHeight = (21.5f * fontScale).sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTable(
    table: MdBlock.Table,
    textColor: Color,
    isUserBubble: Boolean
) {
    val borderColor = if (isUserBubble) Color(0xFF34343C) else Color(0xFFDADAE0)
    val headerBg = if (isUserBubble) Color(0xFF25252C) else Color(0xFFE7E7EC)
    val stripeBg = if (isUserBubble) Color(0xFF1A1A20) else Color(0xFFF9F9FB)
    val colCount = maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MausDimens.RadiusItem))
            .border(1.dp, borderColor, RoundedCornerShape(MausDimens.RadiusItem))
            .horizontalScroll(rememberScrollState())
    ) {
        // Header row
        Row(
            modifier = Modifier
                .background(headerBg)
                .padding(vertical = 7.dp, horizontal = 8.dp)
        ) {
            for (c in 0 until colCount) {
                val cell = table.headers.getOrNull(c).orEmpty()
                val styled = remember(cell, textColor, isUserBubble) {
                    parseInlineMarkdown(cell, textColor, isUserBubble)
                }
                Text(
                    text = styled,
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .widthIn(min = 76.dp, max = 180.dp)
                        .padding(horizontal = 6.dp)
                )
            }
        }
        // Data rows
        table.rows.forEachIndexed { rIdx, row ->
            HorizontalDivider(thickness = 0.7.dp, color = borderColor)
            Row(
                modifier = Modifier
                    .background(if (rIdx % 2 == 1) stripeBg else Color.Transparent)
                    .padding(vertical = 7.dp, horizontal = 8.dp)
            ) {
                for (c in 0 until colCount) {
                    val cell = row.getOrNull(c).orEmpty()
                    val styled = remember(cell, textColor, isUserBubble) {
                        parseInlineMarkdown(cell, textColor, isUserBubble)
                    }
                    Text(
                        text = styled,
                        color = textColor,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .widthIn(min = 76.dp, max = 180.dp)
                            .padding(horizontal = 6.dp)
                    )
                }
            }
        }
    }
}

private val ANSI_OSC_REGEX = Regex("\u001B\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)")
private val ANSI_CSI_REGEX = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")
private val ANSI_SINGLE_REGEX = Regex("\u001B[@-Z\\\\-_]|\u001B")
private val INVISIBLE_CTRL_REGEX = Regex("[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\uFEFF\uFFFD\u200B-\u200D\u202A-\u202E]")
private val NOISE_TAG_REGEX = Regex("</?(?:details|summary|cite|thinking|antThinking|antml:[^>]*)[^>]*>", RegexOption.IGNORE_CASE)
private val SYSTEM_HARNESS_DOUBLE_PREAMBLE_REGEX = Regex(
    "(?:The following is a|Notice: This is a)\\s*<SYSTEM_(?:MESSAGE|NOTIFICATION)>[^\\n]*\\n*(?=<SYSTEM_(?:MESSAGE|NOTIFICATION)>)",
    RegexOption.IGNORE_CASE
)
private val SYSTEM_HARNESS_BLOCK_REGEX = Regex(
    "(?:(?:The following is a|Notice: This is a)\\s*)?<SYSTEM_(?:MESSAGE|NOTIFICATION)>[\\s\\S]*?</SYSTEM_(?:MESSAGE|NOTIFICATION)>",
    RegexOption.IGNORE_CASE
)
private val SYSTEM_HARNESS_UNCLOSED_REGEX = Regex(
    "(?:(?:The following is a|Notice: This is a)\\s*)?<SYSTEM_(?:MESSAGE|NOTIFICATION)>[\\s\\S]*$",
    RegexOption.IGNORE_CASE
)
private val SYSTEM_HARNESS_PREAMBLE_REGEX = Regex(
    "^(?:The following is a|Notice: This is a)\\s*<SYSTEM_(?:MESSAGE|NOTIFICATION)>[^\\n]*\\n?",
    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
)
private val SYSTEM_HARNESS_ORPHAN_REGEX = Regex("</?SYSTEM_(?:MESSAGE|NOTIFICATION)>", RegexOption.IGNORE_CASE)
private val BR_TAG_REGEX = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val MD_ESCAPE_REGEX = Regex("\\\\([\\\\`*_{}\\[\\]()#+\\-.!~|])")
private val DIGEST_WITH_REPLY_REGEX = Regex(
    "^\\s*\\[digest\\]\\s*(?:.*?(?:·|\\n)\\s*)?reply\\s*:\\s*",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)
private val DIGEST_PREFIX_ONLY_REGEX = Regex("^\\s*\\[digest\\]\\s*·?\\s*", RegexOption.IGNORE_CASE)
private val DIGEST_TRAILING_REPLY_REGEX = Regex("(?:\\s*·\\s*|\\n\\s*)reply\\s*:[\\s\\S]*$", RegexOption.IGNORE_CASE)
private val TOOL_PREVIEW_NOTE_REGEX = Regex("\\s*\\(from tool previews\\)", RegexOption.IGNORE_CASE)

/**
 * Extracts only the compact tool/files summary from an upstream `[digest]` receipt, stripping
 * the trailing `reply:` duplicate so showing tool logs never prints the bot's reply a second time.
 */
fun extractDigestToolSummary(raw: String): String {
    if (raw.isBlank()) return ""
    var cleaned = raw.replace("\r\n", "\n").replace('\r', '\n')
    cleaned = ANSI_OSC_REGEX.replace(cleaned, "")
    cleaned = ANSI_CSI_REGEX.replace(cleaned, "")
    cleaned = ANSI_SINGLE_REGEX.replace(cleaned, "")
    cleaned = INVISIBLE_CTRL_REGEX.replace(cleaned, "")
    cleaned = DIGEST_PREFIX_ONLY_REGEX.replaceFirst(cleaned, "")
    cleaned = DIGEST_TRAILING_REPLY_REGEX.replaceFirst(cleaned, "")
    cleaned = TOOL_PREVIEW_NOTE_REGEX.replace(cleaned, "")
    cleaned = cleaned.trim().trim('·', ' ')
    if (cleaned.startsWith("reply:", ignoreCase = true)) return ""
    return cleaned
}

/**
 * Cleans ANSI escape codes, invisible control characters, leaked wrapper tags, HTML entities,
 * and internal digest/reply wrappers before rendering or displaying message text.
 */
fun sanitizeMessageText(raw: String, replaceBr: Boolean = true): String {
    if (raw.isEmpty()) return ""
    var cleaned = raw.replace("\r\n", "\n").replace('\r', '\n')
    cleaned = ANSI_OSC_REGEX.replace(cleaned, "")
    cleaned = ANSI_CSI_REGEX.replace(cleaned, "")
    cleaned = ANSI_SINGLE_REGEX.replace(cleaned, "")
    cleaned = INVISIBLE_CTRL_REGEX.replace(cleaned, "")
    cleaned = SYSTEM_HARNESS_DOUBLE_PREAMBLE_REGEX.replace(cleaned, "")
    cleaned = SYSTEM_HARNESS_BLOCK_REGEX.replace(cleaned, "")
    cleaned = SYSTEM_HARNESS_UNCLOSED_REGEX.replace(cleaned, "")
    cleaned = SYSTEM_HARNESS_PREAMBLE_REGEX.replace(cleaned, "")
    cleaned = SYSTEM_HARNESS_ORPHAN_REGEX.replace(cleaned, "")
    cleaned = NOISE_TAG_REGEX.replace(cleaned, "")
    cleaned = cleaned
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
    if (cleaned.trimStart().startsWith("[digest]", ignoreCase = true)) {
        val strippedReply = DIGEST_WITH_REPLY_REGEX.replaceFirst(cleaned, "")
        cleaned = if (strippedReply !== cleaned && strippedReply.length < cleaned.length) {
            strippedReply
        } else {
            TOOL_PREVIEW_NOTE_REGEX.replace(DIGEST_PREFIX_ONLY_REGEX.replaceFirst(cleaned, ""), "")
        }
    }
    if (replaceBr) {
        cleaned = BR_TAG_REGEX.replace(cleaned, "\n")
    }
    return cleaned
}

private val ATTACHED_TAG_LINE_REGEX = Regex(
    "^\\s*<(attached-image|attached-file)\\b([^>]*)/>\\s*$",
    setOf(RegexOption.IGNORE_CASE)
)
private val ATTACHED_TAG_INLINE_REGEX = Regex(
    "<(attached-image|attached-file)\\b[^>]*/?>",
    setOf(RegexOption.IGNORE_CASE)
)
private val XML_ATTR_REGEX = Regex("([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*=\\s*\"([^\"]*)\"")

data class ParsedTranscriptContent(
    val displayText: String,
    val attachments: List<WireAttachment>
)

private val XML_ATTR_UNESCAPE_REGEX = Regex("&(quot|lt|gt|amp);|&#(9|10|13);")
private val MD_PREVIEW_FENCE_REGEX = Regex("```[a-zA-Z0-9_-]*")
private val MD_PREVIEW_LINK_REGEX = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
private val MD_PREVIEW_PREFIX_REGEX = Regex("(?m)^\\s*(?:#{1,6}\\s+|>+\\s*|[-*+]\\s+|\\d+\\.\\s+)")
private val MD_PREVIEW_STYLE_REGEX = Regex("(?<!\\\\)(\\*{1,3}|__|~~|`)(.+?)(?<!\\\\)\\1")
private val MD_WHITESPACE_REGEX = Regex("\\s+")
private val MD_HR_DIVIDER_REGEX = Regex("^([-*_])\\1{2,}$")
private val MD_HEADING_REGEX = Regex("^(#{1,6})\\s+(.+)$")
private val MD_PARA_HEADING_CHECK_REGEX = Regex("^#{1,6}\\s+.*")
private val MD_MULTI_BLANK_LINE_REGEX = Regex("\n{3,}")
private val MD_INLINE_TOKEN_REGEX = Regex(
    "(\\\\[\\\\`*_{}\\[\\]()#+\\-.!~|]|\\[[^\\]]+\\]\\([^)\\s]+\\)|https?://[^\\s)\\]>，。；！？、]+|\\*\\*\\*[^*]+\\*\\*\\*|\\*\\*[^*]+\\*\\*|__[^_]+__|~~[^~]+~~|`[^`]+`|\\*[^*\\s][^*]*\\*)"
)

private fun unescapeXmlAttribute(value: String): String {
    return XML_ATTR_UNESCAPE_REGEX.replace(value) { m ->
        when (m.groupValues[2]) {
            "9" -> "\t"
            "10" -> "\n"
            "13" -> "\r"
            else -> when (m.groupValues[1]) {
                "quot" -> "\""
                "lt" -> "<"
                "gt" -> ">"
                "amp" -> "&"
                else -> m.value
            }
        }
    }
}

/**
 * Parses `<attached-image path="..." name="..." />` and `<attached-file ... />` tags outside
 * fenced code blocks into structured [WireAttachment] entries and clean visible body text.
 */
fun extractTranscriptAttachments(rawText: String): ParsedTranscriptContent {
    if (rawText.isBlank()) return ParsedTranscriptContent("", emptyList())
    val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split("\n")
    val keptLines = mutableListOf<String>()
    val attachments = mutableListOf<WireAttachment>()
    var fenceChar: Char? = null
    var fenceLen = 0

    for (line in lines) {
        val trimmedStart = line.trimStart()
        val indentLen = line.length - trimmedStart.length
        if (indentLen <= 3 && (trimmedStart.startsWith("```") || trimmedStart.startsWith("~~~"))) {
            val ch = trimmedStart[0]
            var count = 0
            while (count < trimmedStart.length && trimmedStart[count] == ch) count++
            if (fenceChar == null) {
                fenceChar = ch
                fenceLen = count
            } else if (ch == fenceChar && count >= fenceLen && trimmedStart.substring(count).isBlank()) {
                fenceChar = null
                fenceLen = 0
            }
            keptLines.add(line)
            continue
        }
        if (fenceChar == null && indentLen <= 3) {
            val tagMatch = ATTACHED_TAG_LINE_REGEX.matchEntire(line)
            if (tagMatch != null) {
                val tagName = tagMatch.groupValues[1].lowercase()
                val attrsRaw = tagMatch.groupValues[2]
                val attrs = HashMap<String, String>()
                XML_ATTR_REGEX.findAll(attrsRaw).forEach { m ->
                    attrs[m.groupValues[1].lowercase()] = unescapeXmlAttribute(m.groupValues[2])
                }
                val path = attrs["path"].orEmpty()
                if (path.isNotBlank()) {
                    val isImg = tagName == "attached-image"
                    val name = attrs["name"]?.takeIf { it.isNotBlank() }
                        ?: path.replace('\\', '/').substringAfterLast('/')
                    attachments.add(
                        WireAttachment(
                            kind = if (isImg) "image" else "file",
                            path = path,
                            name = name
                        )
                    )
                    continue
                }
            }
        }
        keptLines.add(line)
    }

    val cleanedText = MD_MULTI_BLANK_LINE_REGEX.replace(keptLines.joinToString("\n"), "\n\n").trim()
    return ParsedTranscriptContent(cleanedText, attachments)
}

/**
 * Strips Markdown markup and noisy symbols into clean single-line text for list previews & notifications.
 */
fun stripMarkdownForPreview(raw: String): String {
    if (raw.isBlank()) return ""
    val withoutAttach = ATTACHED_TAG_INLINE_REGEX.replace(raw) { m ->
        if (m.groupValues[1].equals("attached-image", ignoreCase = true)) "[图片]" else "[文件]"
    }
    var text = sanitizeMessageText(withoutAttach, replaceBr = true)
    text = MD_PREVIEW_FENCE_REGEX.replace(text, " ")
    text = MD_PREVIEW_LINK_REGEX.replace(text, "$1")
    text = MD_PREVIEW_PREFIX_REGEX.replace(text, "")
    text = MD_PREVIEW_STYLE_REGEX.replace(text, "$2")
    text = MD_ESCAPE_REGEX.replace(text, "$1")
    text = text.replace("**", "").replace("`", "")
    return MD_WHITESPACE_REGEX.replace(text, " ").trim()
}

private fun restoreBrNewlines(text: String): String = BR_TAG_REGEX.replace(text, "\n")

fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val cleaned = sanitizeMessageText(raw, replaceBr = false)
    if (cleaned.isBlank()) return emptyList()
    val lines = cleaned.split("\n")
    val blocks = mutableListOf<MdBlock>()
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
                codeLines.add(restoreBrNewlines(lines[i]))
                i++
            }
            if (i < lines.size) i++ // skip closing ```
            blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        // Horizontal divider
        if (MD_HR_DIVIDER_REGEX.matches(trimmed)) {
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        // Headings # .. ######
        val headingMatch = MD_HEADING_REGEX.find(trimmed)
        if (headingMatch != null) {
            blocks.add(
                MdBlock.Heading(
                    headingMatch.groupValues[1].length,
                    restoreBrNewlines(headingMatch.groupValues[2].trim())
                )
            )
            i++
            continue
        }

        // GFM Table: current line has pipes and next line is separator |---|---|
        if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparatorLine(lines[i + 1])) {
            val headers = splitTableRow(trimmed)
            i += 2 // skip header + separator
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val rTrim = lines[i].trim()
                if (rTrim.isEmpty() || !rTrim.contains("|")) break
                rows.add(splitTableRow(rTrim))
                i++
            }
            blocks.add(MdBlock.Table(headers, rows))
            continue
        }

        // Blockquote
        if (trimmed.startsWith(">")) {
            val qLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                qLines.add(restoreBrNewlines(lines[i].trim().removePrefix(">").trimStart()))
                i++
            }
            blocks.add(MdBlock.Blockquote(qLines))
            continue
        }

        // Bullet / Ordered / Task List
        if (isListLine(trimmed)) {
            val items = mutableListOf<MdListItem>()
            while (i < lines.size && isListLine(lines[i].trim())) {
                items.add(parseListItem(restoreBrNewlines(lines[i].trim())))
                i++
            }
            blocks.add(MdBlock.BulletList(items))
            continue
        }

        // Paragraph (accumulate consecutive plain lines)
        val paraLines = mutableListOf<String>()
        while (i < lines.size) {
            val cur = lines[i]
            val curTrim = cur.trim()
            if (curTrim.isEmpty() ||
                curTrim.startsWith("```") ||
                MD_PARA_HEADING_CHECK_REGEX.matches(curTrim) ||
                curTrim.startsWith(">") ||
                isListLine(curTrim) ||
                MD_HR_DIVIDER_REGEX.matches(curTrim) ||
                (curTrim.contains("|") && i + 1 < lines.size && isTableSeparatorLine(lines[i + 1]))
            ) {
                break
            }
            paraLines.add(restoreBrNewlines(cur))
            i++
        }
        if (paraLines.isNotEmpty()) {
            blocks.add(MdBlock.Paragraph(paraLines.joinToString("\n")))
        }
    }

    if (blocks.isEmpty()) {
        blocks.add(MdBlock.Paragraph(restoreBrNewlines(cleaned)))
    }
    return blocks
}

private fun isTableSeparatorLine(line: String): Boolean {
    val trimmed = line.trim().trim('|').trim()
    if (trimmed.isEmpty() || !line.contains("-")) return false
    return trimmed.split("|").all { col ->
        col.trim().matches(Regex("^:?-{2,}:?$"))
    }
}

private fun splitTableRow(line: String): List<String> {
    var s = line.trim()
    if (s.startsWith("|")) s = s.substring(1)
    if (s.endsWith("|")) s = s.substring(0, s.length - 1)
    return s.split("|").map { restoreBrNewlines(it.trim()) }
}

private fun isListLine(trimmed: String): Boolean {
    return trimmed.startsWith("- ") ||
        trimmed.startsWith("* ") ||
        trimmed.startsWith("+ ") ||
        trimmed.matches(Regex("^\\d+\\.\\s+.*"))
}

private fun parseListItem(trimmed: String): MdListItem {
    val taskMatch = Regex("^[-*+]\\s+\\[([ xX])]\\s+(.*)$").find(trimmed)
    if (taskMatch != null) {
        val checked = taskMatch.groupValues[1].equals("x", ignoreCase = true)
        return MdListItem(marker = "", text = taskMatch.groupValues[2], checked = checked)
    }
    val orderedMatch = Regex("^(\\d+\\.)\\s+(.*)$").find(trimmed)
    if (orderedMatch != null) {
        return MdListItem(marker = orderedMatch.groupValues[1], text = orderedMatch.groupValues[2])
    }
    val content = trimmed.drop(2).trimStart()
    return MdListItem(marker = "•", text = content)
}

private fun parseInlineMarkdown(
    text: String,
    baseColor: Color,
    isUserBubble: Boolean
): AnnotatedString {
    val codeBg = if (isUserBubble) Color(0xFF2D2D36) else Color(0xFFE3E3EA)
    val linkColor = if (isUserBubble) Color(0xFF7CC4FF) else Color(0xFF0066CC)

    return buildAnnotatedString {
        var idx = 0
        for (match in MD_INLINE_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > idx) {
                append(text.substring(idx, match.range.first))
            }
            val tok = match.value
            when {
                tok.startsWith("\\") && tok.length == 2 -> {
                    append(tok[1])
                }
                tok.startsWith("[") && tok.contains("](") && tok.endsWith(")") -> {
                    val splitIdx = tok.indexOf("](")
                    val label = MD_ESCAPE_REGEX.replace(tok.substring(1, splitIdx), "$1")
                    val url = tok.substring(splitIdx + 2, tok.length - 1)
                    if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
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
                        ) {
                            append(label)
                        }
                    } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = linkColor)) {
                            append(label)
                        }
                    }
                }
                tok.startsWith("http://") || tok.startsWith("https://") -> {
                    withLink(
                        LinkAnnotation.Url(
                            url = tok,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) {
                        append(tok)
                    }
                }
                tok.startsWith("***") && tok.endsWith("***") && tok.length > 6 -> {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            fontStyle = FontStyle.Italic,
                            color = baseColor
                        )
                    ) {
                        append(MD_ESCAPE_REGEX.replace(tok.substring(3, tok.length - 3), "$1"))
                    }
                }
                (tok.startsWith("**") && tok.endsWith("**") && tok.length > 4) ||
                    (tok.startsWith("__") && tok.endsWith("__") && tok.length > 4) -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor)) {
                        append(MD_ESCAPE_REGEX.replace(tok.substring(2, tok.length - 2), "$1"))
                    }
                }
                tok.startsWith("~~") && tok.endsWith("~~") && tok.length > 4 -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = baseColor.copy(alpha = 0.7f))) {
                        append(MD_ESCAPE_REGEX.replace(tok.substring(2, tok.length - 2), "$1"))
                    }
                }
                tok.startsWith("`") && tok.endsWith("`") && tok.length > 2 -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            fontSize = 13.5.sp
                        )
                    ) {
                        append(" ${tok.substring(1, tok.length - 1)} ")
                    }
                }
                tok.startsWith("*") && tok.endsWith("*") && tok.length > 2 -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = baseColor)) {
                        append(MD_ESCAPE_REGEX.replace(tok.substring(1, tok.length - 1), "$1"))
                    }
                }
                else -> append(tok)
            }
            idx = match.range.last + 1
        }
        if (idx < text.length) {
            append(text.substring(idx))
        }
    }
}
