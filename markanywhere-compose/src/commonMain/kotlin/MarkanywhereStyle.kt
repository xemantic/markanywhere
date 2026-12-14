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

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * How the default components render a [MarkanywhereDocument].
 *
 * [MarkanywhereDefaults.style] derives one from the current [MaterialTheme];
 * adjust it with [copy].
 *
 * @property text the style of paragraph text, and the base of every other text.
 * @property headings the styles of the heading levels 1 to 6, in order.
 * @property inlineCode the style of inline code and inline math.
 * @property highlight the style of `==highlighted==` text.
 * @property links the style of links.
 * @property codeBlock the style of the text of a code block and display math.
 * @property codeBlockBackground the background of a code block.
 * @property codeBlockShape the shape of a code block's background.
 * @property codeBlockPadding the padding around the text of a code block.
 * @property quoteBarColor the color of the bar along a block quote.
 * @property quoteBarWidth the width of the bar along a block quote.
 * @property quoteIndent the space between the bar and a block quote's content.
 * @property quoteContentColor the content color inside a block quote.
 * @property tableBorderColor the color of the table grid lines.
 * @property tableBorderWidth the width of the table grid lines.
 * @property tableHeaderBackground the background of a table's header cells.
 * @property tableCellPadding the padding inside a table cell.
 * @property tableMinColumnWidth the width a table column is never squeezed below;
 *   a table whose columns do not fit scrolls horizontally instead.
 * @property tableMaxColumnWidth the width at which a table column starts wrapping its text.
 * @property listMarkerGap the space between a list marker and the item's content.
 * @property listItemSpacing the space between list items, and between the blocks of an item.
 * @property blockSpacing the space between blocks.
 * @property dividerColor the color of a thematic break.
 * @property inlineImageSize the size of the placeholder of an image within text.
 */
@Immutable
public data class MarkanywhereStyle(
    public val text: TextStyle,
    public val headings: List<TextStyle>,
    public val inlineCode: SpanStyle,
    public val highlight: SpanStyle,
    public val links: TextLinkStyles,
    public val codeBlock: TextStyle,
    public val codeBlockBackground: Color,
    public val codeBlockShape: Shape,
    public val codeBlockPadding: PaddingValues,
    public val quoteBarColor: Color,
    public val quoteBarWidth: Dp,
    public val quoteIndent: Dp,
    public val quoteContentColor: Color,
    public val tableBorderColor: Color,
    public val tableBorderWidth: Dp,
    public val tableHeaderBackground: Color,
    public val tableCellPadding: PaddingValues,
    public val tableMinColumnWidth: Dp,
    public val tableMaxColumnWidth: Dp,
    public val listMarkerGap: Dp,
    public val listItemSpacing: Dp,
    public val blockSpacing: Dp,
    public val dividerColor: Color,
    public val inlineImageSize: TextUnit,
) {

    init {
        require(headings.size == 6) { "headings must hold the styles of the 6 levels, got ${headings.size}" }
    }

    /** The style of a heading of the given [level], clamped to 1–6. */
    public fun heading(level: Int): TextStyle = headings[level.coerceIn(1, 6) - 1]

}

/** Defaults of this module derived from Material 3. */
public object MarkanywhereDefaults {

    /**
     * The [MarkanywhereStyle] matching the current [MaterialTheme].
     */
    @Composable
    @ReadOnlyComposable
    public fun style(): MarkanywhereStyle {
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        val text = typography.bodyLarge
        val monospace = typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
        return MarkanywhereStyle(
            text = text,
            headings = listOf(
                typography.headlineMedium,
                typography.headlineSmall,
                typography.titleLarge,
                typography.titleMedium,
                typography.titleSmall,
                typography.labelLarge,
            ),
            inlineCode = SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 0.9.em,
                background = colors.surfaceContainerHighest,
            ),
            highlight = SpanStyle(
                background = colors.tertiaryContainer,
                color = colors.onTertiaryContainer,
            ),
            links = TextLinkStyles(
                style = SpanStyle(
                    color = colors.primary,
                    textDecoration = TextDecoration.Underline,
                ),
            ),
            codeBlock = monospace,
            codeBlockBackground = colors.surfaceContainerHigh,
            codeBlockShape = RoundedCornerShape(8.dp),
            codeBlockPadding = PaddingValues(12.dp),
            quoteBarColor = colors.outlineVariant,
            quoteBarWidth = 4.dp,
            quoteIndent = 12.dp,
            quoteContentColor = colors.onSurfaceVariant,
            tableBorderColor = colors.outlineVariant,
            tableBorderWidth = 1.dp,
            tableHeaderBackground = colors.surfaceContainer,
            tableCellPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            tableMinColumnWidth = 48.dp,
            tableMaxColumnWidth = 320.dp,
            listMarkerGap = 8.dp,
            listItemSpacing = 4.dp,
            blockSpacing = 12.dp,
            dividerColor = colors.outlineVariant,
            inlineImageSize = 1.25.em,
        )
    }

}
