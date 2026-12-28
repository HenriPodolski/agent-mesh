package com.webjected.agentmesh.ui.components.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.webjected.agentmesh.R
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import com.webjected.agentmesh.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as MdText
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/**
 * Pure parsed representation of top-level Markdown blocks, decoupled from Compose
 * so it can be unit-tested cleanly on the JVM.
 */
sealed interface MarkdownBlock {
    data class HeadingBlock(val level: Int, val node: Node) : MarkdownBlock
    data class ParagraphBlock(val node: Node) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class TableData(
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : MarkdownBlock
    data class BulletListBlock(val items: List<List<MarkdownBlock>>) : MarkdownBlock
    data class OrderedListBlock(val startNumber: Int, val items: List<List<MarkdownBlock>>) : MarkdownBlock
    data class BlockQuoteBlock(val children: List<MarkdownBlock>) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

object MarkdownParser {
    private val parser: Parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
        .build()

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()
        val document = parser.parse(markdown)
        return collectBlocks(document)
    }

    private fun collectBlocks(parent: Node): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        var child = parent.firstChild
        while (child != null) {
            when (child) {
                is Heading -> blocks += MarkdownBlock.HeadingBlock(child.level, child)
                is Paragraph -> blocks += MarkdownBlock.ParagraphBlock(child)
                is FencedCodeBlock -> {
                    val lang = child.info.orEmpty().trim().substringBefore(' ')
                    blocks += MarkdownBlock.CodeBlock(
                        language = lang.ifBlank { "code" },
                        code = child.literal.orEmpty().trimEnd('\n'),
                    )
                }
                is IndentedCodeBlock -> {
                    blocks += MarkdownBlock.CodeBlock(
                        language = "code",
                        code = child.literal.orEmpty().trimEnd('\n'),
                    )
                }
                is TableBlock -> blocks += extractTable(child)
                is BulletList -> blocks += MarkdownBlock.BulletListBlock(extractListItems(child))
                is OrderedList -> blocks += MarkdownBlock.OrderedListBlock(
                    startNumber = child.markerStartNumber ?: 1,
                    items = extractListItems(child),
                )
                is BlockQuote -> blocks += MarkdownBlock.BlockQuoteBlock(collectBlocks(child))
                is ThematicBreak -> blocks += MarkdownBlock.HorizontalRule
                is HtmlBlock -> htmlBlock(child.literal.orEmpty())?.let { blocks += it }
                else -> {
                    val nested = collectBlocks(child)
                    if (nested.isNotEmpty()) blocks += nested
                }
            }
            child = child.next
        }
        return blocks
    }

    // Tags that models use for layout. Their text matters, the tag itself does not.
    private val LAYOUT_TAG = Regex(
        """</?(?:details|summary|p|div|span|center|b|strong|i|em|u|s|del|ins|mark|small|sub|sup|kbd|font|a|h[1-6]|hr)(?:\s[^>]*)?/?>""",
        RegexOption.IGNORE_CASE,
    )
    private val LINE_BREAK_TAG = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val HTML_COMMENT = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val ANY_TAG = Regex("""</?[a-zA-Z!?][^>]*>""")

    /**
     * CommonMark reads anything tag-shaped as HTML, including `List<String>` in a sentence.
     * Layout tags are resolved to plain text and everything else stays visible as written.
     */
    fun htmlToVisibleText(html: String): String = html
        .replace(HTML_COMMENT, "")
        .replace(LINE_BREAK_TAG, "\n")
        .replace(LAYOUT_TAG, "")

    private fun htmlBlock(html: String): MarkdownBlock? {
        val text = htmlToVisibleText(html).trim()
        if (text.isEmpty()) return null
        if (ANY_TAG.containsMatchIn(text)) return MarkdownBlock.CodeBlock(language = "html", code = html.trim())
        val paragraph = Paragraph()
        text.lines().forEachIndexed { index, line ->
            if (index > 0) paragraph.appendChild(HardLineBreak())
            paragraph.appendChild(MdText(line.trim()))
        }
        return MarkdownBlock.ParagraphBlock(paragraph)
    }

    private fun extractListItems(listNode: Node): List<List<MarkdownBlock>> {
        val items = mutableListOf<List<MarkdownBlock>>()
        var child = listNode.firstChild
        while (child != null) {
            if (child is ListItem) {
                items += collectBlocks(child)
            }
            child = child.next
        }
        return items
    }

    private fun extractTable(table: TableBlock): MarkdownBlock.TableData {
        val headers = mutableListOf<String>()
        val rows = mutableListOf<List<String>>()
        var section = table.firstChild
        while (section != null) {
            when (section) {
                is TableHead -> {
                    var row = section.firstChild
                    while (row != null) {
                        if (row is TableRow) {
                            headers += extractRowCells(row)
                        }
                        row = row.next
                    }
                }
                is TableBody -> {
                    var row = section.firstChild
                    while (row != null) {
                        if (row is TableRow) {
                            rows += extractRowCells(row)
                        }
                        row = row.next
                    }
                }
            }
            section = section.next
        }
        return MarkdownBlock.TableData(headers = headers, rows = rows)
    }

    private fun extractRowCells(row: TableRow): List<String> {
        val cells = mutableListOf<String>()
        var cell = row.firstChild
        while (cell != null) {
            if (cell is TableCell) {
                cells += extractPlainText(cell).trim()
            }
            cell = cell.next
        }
        return cells
    }

    fun extractPlainText(node: Node): String {
        val sb = StringBuilder()
        fun walk(n: Node) {
            when (n) {
                is MdText -> sb.append(n.literal)
                is Code -> sb.append(n.literal)
                is HtmlInline -> sb.append(htmlToVisibleText(n.literal.orEmpty()))
                is SoftLineBreak -> sb.append(' ')
                is HardLineBreak -> sb.append('\n')
                else -> {
                    var c = n.firstChild
                    while (c != null) {
                        walk(c)
                        c = c.next
                    }
                }
            }
        }
        walk(node)
        return sb.toString()
    }
}

private const val ASYNC_MARKDOWN_PARSE_THRESHOLD = 2_500
private const val ASYNC_CODE_HIGHLIGHT_THRESHOLD = 4_000

@Composable
fun MarkdownRenderer(
    markdown: String,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
) {
    // Small/medium replies parse synchronously (<1ms) to avoid a 1-frame flash;
    // long documents parse on Dispatchers.Default while keeping previous blocks visible.
    val syncBlocks = remember(markdown) {
        if (markdown.length <= ASYNC_MARKDOWN_PARSE_THRESHOLD) {
            MarkdownParser.parse(markdown)
        } else {
            null
        }
    }
    var asyncBlocks by remember { mutableStateOf<List<MarkdownBlock>>(emptyList()) }
    // One long-lived loop: restarting per update would cancel every parse slower than the stream.
    // snapshotFlow skips the versions that arrived while a parse was running.
    val latestMarkdown by rememberUpdatedState(markdown)
    LaunchedEffect(Unit) {
        snapshotFlow { latestMarkdown }.collect { source ->
            asyncBlocks = if (source.length > ASYNC_MARKDOWN_PARSE_THRESHOLD) {
                withContext(Dispatchers.Default) { MarkdownParser.parse(source) }
            } else {
                emptyList()
            }
        }
    }
    val blocks = syncBlocks ?: asyncBlocks.ifEmpty {
        remember(markdown.take(ASYNC_MARKDOWN_PARSE_THRESHOLD)) {
            MarkdownParser.parse(markdown.take(ASYNC_MARKDOWN_PARSE_THRESHOLD))
        }
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            blocks.forEachIndexed { index, block ->
                val appendCursor = isStreaming && index == blocks.lastIndex
                RenderMarkdownBlock(
                    block = block,
                    isDark = isDark,
                    appendStreamingCursor = appendCursor,
                    onCopyCode = onCopyCode,
                )
            }
        }
    }
}

@Composable
private fun RenderMarkdownBlock(
    block: MarkdownBlock,
    isDark: Boolean,
    appendStreamingCursor: Boolean,
    onCopyCode: (String) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainer
    val codeColor = MaterialTheme.colorScheme.onSurface

    when (block) {
        is MarkdownBlock.HeadingBlock -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            }
            val inlineText = remember(block.node, primary, codeBg, codeColor, appendStreamingCursor) {
                buildInlineAnnotatedString(block.node, primary, codeBg, codeColor, appendStreamingCursor)
            }
            Text(
                text = inlineText,
                style = style,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp),
            )
        }

        is MarkdownBlock.ParagraphBlock -> {
            val inlineText = remember(block.node, primary, codeBg, codeColor, appendStreamingCursor) {
                buildInlineAnnotatedString(block.node, primary, codeBg, codeColor, appendStreamingCursor)
            }
            Text(
                text = inlineText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        is MarkdownBlock.CodeBlock -> {
            RichCodeBlock(
                language = block.language,
                code = block.code,
                isDark = isDark,
                onCopy = { onCopyCode(block.code) },
            )
        }

        is MarkdownBlock.TableData -> {
            RichDataTable(table = block)
        }

        is MarkdownBlock.BulletListBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEachIndexed { idx, itemBlocks ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            itemBlocks.forEachIndexed { bIdx, child ->
                                RenderMarkdownBlock(
                                    block = child,
                                    isDark = isDark,
                                    appendStreamingCursor = appendStreamingCursor &&
                                        idx == block.items.lastIndex &&
                                        bIdx == itemBlocks.lastIndex,
                                    onCopyCode = onCopyCode,
                                )
                            }
                        }
                    }
                }
            }
        }

        is MarkdownBlock.OrderedListBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEachIndexed { idx, itemBlocks ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                    ) {
                        Text(
                            text = "${block.startNumber + idx}.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            itemBlocks.forEachIndexed { bIdx, child ->
                                RenderMarkdownBlock(
                                    block = child,
                                    isDark = isDark,
                                    appendStreamingCursor = appendStreamingCursor &&
                                        idx == block.items.lastIndex &&
                                        bIdx == itemBlocks.lastIndex,
                                    onCopyCode = onCopyCode,
                                )
                            }
                        }
                    }
                }
            }
        }

        is MarkdownBlock.BlockQuoteBlock -> {
            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(AgentMeshTheme.extendedColors.glacierAccent),
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        block.children.forEach { child ->
                            RenderMarkdownBlock(
                                block = child,
                                isDark = isDark,
                                appendStreamingCursor = false,
                                onCopyCode = onCopyCode,
                            )
                        }
                    }
                }
            }
        }

        is MarkdownBlock.HorizontalRule -> {
            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

private fun buildInlineAnnotatedString(
    container: Node,
    linkColor: Color,
    inlineCodeBg: Color,
    inlineCodeColor: Color,
    appendCursor: Boolean,
): AnnotatedString = buildAnnotatedString {
    fun visit(node: Node) {
        when (node) {
            is MdText -> append(node.literal)
            is SoftLineBreak -> append(" ")
            is HardLineBreak -> append("\n")
            is HtmlInline -> append(MarkdownParser.htmlToVisibleText(node.literal.orEmpty()))
            is Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        background = inlineCodeBg,
                        color = inlineCodeColor,
                    ),
                )
                append(" ${node.literal} ")
                pop()
            }
            is StrongEmphasis -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                var c = node.firstChild
                while (c != null) {
                    visit(c)
                    c = c.next
                }
                pop()
            }
            is Emphasis -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                var c = node.firstChild
                while (c != null) {
                    visit(c)
                    c = c.next
                }
                pop()
            }
            is Strikethrough -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                var c = node.firstChild
                while (c != null) {
                    visit(c)
                    c = c.next
                }
                pop()
            }
            is Link -> {
                val url = node.destination.orEmpty()
                if (url.isNotBlank()) {
                    pushLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium,
                                ),
                            ),
                        ),
                    )
                }
                var c = node.firstChild
                while (c != null) {
                    visit(c)
                    c = c.next
                }
                if (url.isNotBlank()) pop()
            }
            else -> {
                var c = node.firstChild
                while (c != null) {
                    visit(c)
                    c = c.next
                }
            }
        }
    }

    var child = container.firstChild
    while (child != null) {
        visit(child)
        child = child.next
    }
    if (appendCursor) {
        append(" ▍")
    }
}

@Composable
fun RichCodeBlock(
    language: String,
    code: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    var copied by remember { mutableStateOf(false) }
    var expandedFullscreen by remember { mutableStateOf(false) }
    val extendedColors = com.webjected.agentmesh.ui.theme.AgentMeshTheme.extendedColors
    val syncHighlighted = remember(code, language, extendedColors) {
        if (code.length <= ASYNC_CODE_HIGHLIGHT_THRESHOLD) {
            CodeHighlighter.highlight(code, language, extendedColors)
        } else {
            null
        }
    }
    var asyncHighlighted by remember(language, extendedColors) {
        mutableStateOf<AnnotatedString?>(null)
    }
    // Hand the colours over when a streaming block grows past the threshold.
    if (syncHighlighted != null) SideEffect { asyncHighlighted = syncHighlighted }
    val latestCode by rememberUpdatedState(code)
    LaunchedEffect(language, extendedColors) {
        snapshotFlow { latestCode }.collect { source ->
            if (source.length > ASYNC_CODE_HIGHLIGHT_THRESHOLD) {
                asyncHighlighted = withContext(Dispatchers.Default) {
                    CodeHighlighter.highlight(source, language, extendedColors)
                }
            }
        }
    }
    // While new code streams in, keep the colours already computed and append the rest as plain text.
    val highlighted = syncHighlighted ?: remember(code, asyncHighlighted) {
        val done = asyncHighlighted?.takeIf { code.startsWith(it.text) }
        if (done == null) AnnotatedString(code) else done + AnnotatedString(code.substring(done.length))
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }

    Surface(
        shape = AgentMeshRadius.CodeBlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            AgentMeshRadius.HairlineWidth,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Text(
                    text = if (language == "code") stringResource(R.string.code_label).uppercase() else language.uppercase(),
                    style = AgentMeshMonoStyles.badge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = { expandedFullscreen = true },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = stringResource(R.string.code_fullscreen_expand),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    TextButton(
                        onClick = {
                            copied = true
                            onCopy()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = if (copied) {
                                AgentMeshTheme.extendedColors.success
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(if (copied) R.string.action_copied else R.string.action_copy),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (copied) {
                                AgentMeshTheme.extendedColors.success
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = highlighted,
                    style = AgentMeshMonoStyles.codeBlock,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    if (expandedFullscreen) {
        Dialog(
            onDismissRequest = { expandedFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (language == "code") stringResource(R.string.code_label).uppercase() else language.uppercase(),
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    copied = true
                                    onCopy()
                                },
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    tint = if (copied) {
                                        AgentMeshTheme.extendedColors.success
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(if (copied) R.string.action_copied else R.string.action_copy))
                            }
                            IconButton(onClick = { expandedFullscreen = false }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                            }
                        }
                    }
                    HorizontalDivider(
                        thickness = AgentMeshRadius.HairlineWidth,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SelectionContainer(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(16.dp),
                    ) {
                        Text(
                            text = highlighted,
                            style = AgentMeshMonoStyles.codeBlock,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RichDataTable(
    table: MarkdownBlock.TableData,
    modifier: Modifier = Modifier,
) {
    var expandedFullscreen by remember { mutableStateOf(false) }

    Surface(
        shape = AgentMeshRadius.CodeBlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            AgentMeshRadius.HairlineWidth,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.table_label, table.rows.size, table.headers.size).uppercase(),
                    style = AgentMeshMonoStyles.badge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { expandedFullscreen = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.cd_expand),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            ScrollableTableGrid(table = table)
        }
    }

    if (expandedFullscreen) {
        Dialog(
            onDismissRequest = { expandedFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.table_label, table.rows.size, table.headers.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        IconButton(onClick = { expandedFullscreen = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    }
                    HorizontalDivider(
                        thickness = AgentMeshRadius.HairlineWidth,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        ScrollableTableGrid(table = table, wideColumns = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollableTableGrid(
    table: MarkdownBlock.TableData,
    wideColumns: Boolean = false,
) {
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    )
    if (colCount == 0) return

    val minColWidth = if (wideColumns) 136.dp else 108.dp
    val maxColWidth = if (wideColumns) 280.dp else 220.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        if (table.headers.isNotEmpty()) {
            Row(
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                for (c in 0 until colCount) {
                    Text(
                        text = table.headers.getOrElse(c) { "" },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .widthIn(min = minColWidth, max = maxColWidth)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        table.rows.forEachIndexed { rowIdx, row ->
            val bg = if (rowIdx % 2 == 1) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
            } else {
                Color.Transparent
            }
            Row(modifier = Modifier.background(bg)) {
                for (c in 0 until colCount) {
                    Text(
                        text = row.getOrElse(c) { "" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .widthIn(min = minColWidth, max = maxColWidth)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            if (rowIdx < table.rows.lastIndex) {
                HorizontalDivider(
                    thickness = AgentMeshRadius.HairlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}
