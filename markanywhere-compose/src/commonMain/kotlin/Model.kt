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

import androidx.compose.runtime.Immutable

/**
 * A snapshot of a document built from a stream of
 * [com.xemantic.markanywhere.SemanticEvent]s, the model the composables of
 * this module render.
 *
 * A document grows only at its end while the stream is consumed: every
 * [Block] before the last one is complete, and a later snapshot reuses the
 * very same instance for it, so Compose skips it by identity. Only the
 * blocks along the open end of the document are rebuilt.
 *
 * @property blocks the top-level blocks, in document order.
 * @property isComplete whether the stream has ended.
 */
@Immutable
public data class MarkanywhereDocument(
    public val blocks: List<Block>,
    public val isComplete: Boolean,
) {

    public companion object {

        /** The document before any event has arrived. */
        public val EMPTY: MarkanywhereDocument = MarkanywhereDocument(
            blocks = emptyList(),
            isComplete = false
        )

    }

}

/**
 * A block of a [MarkanywhereDocument].
 *
 * Each block has an [id] unique within its document, assigned when the block
 * opens and kept while it grows, so it can serve as a stable key, e.g. of a
 * lazy list item.
 */
@Immutable
public sealed interface Block {

    /** The id of this block, unique within its document. */
    public val id: Int

}

/** A paragraph of inline [content]. */
@Immutable
public data class Paragraph(
    override val id: Int,
    public val content: InlineContent,
) : Block

/** A heading of the given [level] (1–6). */
@Immutable
public data class Heading(
    override val id: Int,
    public val level: Int,
    public val content: InlineContent,
) : Block

/**
 * A block of preformatted [code], e.g. a fenced code block.
 *
 * @property language the info string language (`kotlin` of `` ```kotlin ``), if any.
 */
@Immutable
public data class CodeBlock(
    override val id: Int,
    public val code: String,
    public val language: String?,
) : Block

/** A display math block holding its [tex] source. */
@Immutable
public data class MathBlock(
    override val id: Int,
    public val tex: String,
) : Block

/** A block quote of nested [blocks]. */
@Immutable
public data class BlockQuote(
    override val id: Int,
    public val blocks: List<Block>,
) : Block

/**
 * A list of [items], numbered from [start] when [ordered].
 */
@Immutable
public data class ListBlock(
    override val id: Int,
    public val ordered: Boolean,
    public val start: Int,
    public val items: List<ListItem>,
) : Block

/**
 * An item of a [ListBlock].
 *
 * @property checked the state of a task list item's checkbox, `null` if the item is not a task.
 */
@Immutable
public data class ListItem(
    public val id: Int,
    public val checked: Boolean?,
    public val blocks: List<Block>,
)

/**
 * A table, e.g. a GFM table.
 *
 * Rows may hold fewer cells than [columnCount] (an HTML table, or a row
 * still streaming in); a renderer pads them.
 */
@Immutable
public data class Table(
    override val id: Int,
    public val columnCount: Int,
    public val header: List<TableRow>,
    public val body: List<TableRow>,
) : Block

/** A row of a [Table]. */
@Immutable
public data class TableRow(
    public val id: Int,
    public val cells: List<TableCell>,
)

/** A cell of a [TableRow]. */
@Immutable
public data class TableCell(
    public val content: InlineContent,
    public val isHeader: Boolean,
    public val alignment: CellAlignment?,
)

/** The horizontal alignment of a [TableCell] (the GFM separator's colons). */
public enum class CellAlignment { LEFT, CENTER, RIGHT }

/** A thematic break (`---`, `<hr>`). */
@Immutable
public data class ThematicBreak(
    override val id: Int,
) : Block

/**
 * A document's YAML front matter as a tree of [entries].
 */
@Immutable
public data class FrontMatter(
    override val id: Int,
    public val entries: List<FrontMatterEntry>,
) : Block

/**
 * An entry of [FrontMatter]: a mapping entry when [key] is set, a sequence
 * item otherwise, with either a scalar [value] or nested [children].
 */
@Immutable
public data class FrontMatterEntry(
    public val key: String?,
    public val value: String?,
    public val children: List<FrontMatterEntry>,
)

/**
 * An HTML element with no Markdown equivalent laid out as a block
 * (`<div>`, `<details>`, `<section>`, custom markup like `<x:think>` …),
 * holding its content as nested [blocks].
 *
 * The default renderer lays out the children and ignores the element itself;
 * see [MarkanywhereComponents.html] to render one by its [name].
 */
@Immutable
public data class HtmlBlock(
    override val id: Int,
    public val name: String,
    public val attributes: Map<String, String>,
    public val blocks: List<Block>,
) : Block

/**
 * The inline content of a block: its [text] with formatting [spans] over it.
 *
 * Soft line breaks and runs of whitespace are already collapsed to a single
 * space (except within code and math), a hard line break is a `\n`, and an
 * inline image is a single [OBJECT_REPLACEMENT_CHARACTER] covered by an
 * [InlineStyle.Image] span.
 */
@Immutable
public data class InlineContent(
    public val text: String,
    public val spans: List<InlineSpan>,
) {

    public companion object {

        /** The character standing in the [text] for an inline image. */
        public const val OBJECT_REPLACEMENT_CHARACTER: Char = '￼'

        /** Content with no text. */
        public val EMPTY: InlineContent = InlineContent("", emptyList())

    }

}

/**
 * A [style] applied to the [InlineContent.text] range from [start]
 * (inclusive) to [end] (exclusive).
 *
 * Spans are listed in the order they opened, so an enclosing span precedes
 * the spans nested in it.
 */
@Immutable
public data class InlineSpan(
    public val start: Int,
    public val end: Int,
    public val style: InlineStyle,
)

/** The formatting of an [InlineSpan]. */
@Immutable
public sealed interface InlineStyle {

    /** `*emphasis*`, `<em>`, `<i>` */
    public data object Emphasis : InlineStyle

    /** `**strong**`, `<strong>`, `<b>` */
    public data object Strong : InlineStyle

    /** `~~strikethrough~~`, `<del>`, `<s>` */
    public data object Strikethrough : InlineStyle

    /** `<u>`, `<ins>` */
    public data object Underline : InlineStyle

    /** `==highlight==`, `<mark>` */
    public data object Highlight : InlineStyle

    /** `^superscript^`, `<sup>` */
    public data object Superscript : InlineStyle

    /** `<sub>` */
    public data object Subscript : InlineStyle

    /** `` `code` ``, `<code>`, `<kbd>` */
    public data object Code : InlineStyle

    /** Inline math `$…$`, holding its TeX source as text. */
    public data object Math : InlineStyle

    /** A link to [href]. */
    public data class Link(
        public val href: String,
        public val title: String?,
    ) : InlineStyle

    /** An image at [src], described by [alt]. */
    public data class Image(
        public val src: String,
        public val alt: String,
        public val title: String?,
    ) : InlineStyle

}
