/*
 * Copyright 2026 Kazimierz Pogoda / Xemantic
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.xemantic.markanywhere.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest

/** The default rendering of a [Paragraph]; one holding only images lays them out as blocks. */
@Composable
public fun MarkanywhereParagraph(paragraph: Paragraph, modifier: Modifier = Modifier) {
    val images = paragraph.content.imagesOnly()
    if (images == null) {
        MarkanywhereText(paragraph.content, Markanywhere.style.text, modifier)
    } else {
        val image = Markanywhere.components.image
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Markanywhere.style.listItemSpacing)) {
            images.forEach { image(it, Modifier) }
        }
    }
}

/** The default rendering of a [Heading], exposed to accessibility services as one. */
@Composable
public fun MarkanywhereHeading(heading: Heading, modifier: Modifier = Modifier) {
    MarkanywhereText(
        content = heading.content,
        textStyle = Markanywhere.style.heading(heading.level),
        modifier = modifier.semantics { heading() }
    )
}

/**
 * The default rendering of a [CodeBlock]: unwrapped lines on a background,
 * scrolling horizontally, highlighted by the [MarkanywhereComponents.codeHighlighter].
 */
@Composable
public fun MarkanywhereCodeBlock(block: CodeBlock, modifier: Modifier = Modifier) {
    val style = Markanywhere.style
    val text = rememberHighlightedCode(block.code, block.language, Markanywhere.components.codeHighlighter)
    Box(
        modifier
            .fillMaxWidth()
            .clip(style.codeBlockShape)
            .background(style.codeBlockBackground)
            .horizontalScroll(rememberScrollState())
            .padding(style.codeBlockPadding)
    ) {
        Text(text, style = style.codeBlock, softWrap = false)
    }
}

@Composable
private fun rememberHighlightedCode(
    code: String,
    language: String?,
    highlighter: CodeHighlighter?,
): AnnotatedString {
    var highlighted by remember(language, highlighter) { mutableStateOf<AnnotatedString?>(null) }
    if (highlighter != null) {
        val currentCode by rememberUpdatedState(code)
        // one effect for the life of the block: a growing block's code is
        // highlighted again, the latest version superseding a running call
        LaunchedEffect(language, highlighter) {
            snapshotFlow { currentCode }.collectLatest {
                highlighted = highlighter.highlight(it, language)
            }
        }
    }
    val last = highlighted
    return remember(code, last) {
        when {
            last == null -> AnnotatedString(code)
            last.text == code -> last
            // streaming: the last highlighted version, then the rest plain
            code.startsWith(last.text) -> last + AnnotatedString(code.substring(last.text.length))
            else -> AnnotatedString(code)
        }
    }
}

/**
 * The default rendering of a [MathBlock]: its TeX source, centered — this
 * module renders no math.
 */
@Composable
public fun MarkanywhereMathBlock(block: MathBlock, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Text(block.tex, style = Markanywhere.style.codeBlock, softWrap = false)
    }
}

/** The default rendering of a [BlockQuote]: its blocks next to a vertical bar. */
@Composable
public fun MarkanywhereBlockQuote(block: BlockQuote, modifier: Modifier = Modifier) {
    val style = Markanywhere.style
    CompositionLocalProvider(LocalContentColor provides style.quoteContentColor) {
        MarkanywhereBlocks(
            blocks = block.blocks,
            modifier = modifier
                .drawBehind {
                    val width = style.quoteBarWidth.toPx()
                    val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                    drawRect(style.quoteBarColor, topLeft = Offset(x, 0f), size = Size(width, size.height))
                }
                .padding(start = style.quoteBarWidth + style.quoteIndent)
        )
    }
}

/** The default rendering of a [ThematicBreak]: a divider. */
@Composable
public fun MarkanywhereThematicBreak(
    @Suppress("UNUSED_PARAMETER") block: ThematicBreak,
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(modifier, color = Markanywhere.style.dividerColor)
}

/**
 * The default rendering of [FrontMatter]: a table of its entries, nested
 * keys joined by dots and sequences of scalars by commas.
 */
@Composable
public fun MarkanywhereFrontMatter(block: FrontMatter, modifier: Modifier = Modifier) {
    val table = remember(block) { block.toTable() }
    MarkanywhereTable(table, modifier)
}

/**
 * The default rendering of an [HtmlBlock]: its blocks, the element itself
 * having no rendering.
 */
@Composable
public fun MarkanywhereHtmlBlock(block: HtmlBlock, modifier: Modifier = Modifier) {
    MarkanywhereBlocks(block.blocks, modifier)
}

/**
 * The default rendering of an image: its alt text in a frame, since this
 * module loads no images — replace [MarkanywhereComponents.image] with one
 * backed by an image loader.
 */
@Composable
public fun MarkanywhereImage(image: InlineStyle.Image, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = image.alt.ifEmpty { image.src },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun FrontMatter.toTable(): Table {
    val rows = mutableListOf<TableRow>()
    fun cell(text: String, isHeader: Boolean) = TableCell(InlineContent(text, emptyList()), isHeader, alignment = null)
    // key: the entry's full name, e.g. author.langs[0]
    fun add(key: String, entry: FrontMatterEntry) {
        val scalars = entry.children.all { it.key == null && it.children.isEmpty() }
        when {
            entry.value != null -> rows += TableRow(rows.size, listOf(cell(key, true), cell(entry.value, false)))
            scalars -> rows += TableRow(rows.size, listOf(
                cell(key, true),
                cell(entry.children.joinToString(", ") { it.value ?: "" }, false)
            ))
            else -> entry.children.forEachIndexed { index, child ->
                val childKey = when {
                    child.key == null -> "$key[$index]"
                    key.isEmpty() -> child.key
                    else -> "$key.${child.key}"
                }
                add(childKey, child)
            }
        }
    }
    entries.forEach { add(it.key ?: "", it) }
    return Table(id, columnCount = 2, header = emptyList(), body = rows)
}
