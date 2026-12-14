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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.xemantic.markanywhere.SemanticEvent
import kotlinx.coroutines.flow.Flow

/**
 * Renders a [document] as a column of blocks.
 *
 * Suits a document of moderate length, e.g. a chat message: every block is
 * composed. For a long document, render its blocks as lazy list items with
 * [markanywhere] instead.
 *
 * @param style how the blocks look.
 * @param components the composables rendering each kind of block.
 * @param onLinkClick called with the destination of a clicked link; `null`
 *   opens it with the platform's [androidx.compose.ui.platform.LocalUriHandler].
 * @param selectable whether the text can be selected (and copied) across blocks.
 */
@Composable
public fun Markanywhere(
    document: MarkanywhereDocument,
    modifier: Modifier = Modifier,
    style: MarkanywhereStyle = MarkanywhereDefaults.style(),
    components: MarkanywhereComponents = MarkanywhereComponents.Default,
    onLinkClick: ((String) -> Unit)? = null,
    selectable: Boolean = true,
) {
    ProvideMarkanywhere(style, components, onLinkClick) {
        if (selectable) {
            SelectionContainer(modifier) {
                MarkanywhereBlocks(document.blocks)
            }
        } else {
            MarkanywhereBlocks(document.blocks, modifier)
        }
    }
}

/**
 * Renders the document described by a stream of [events] as it streams in,
 * updating at most once per frame.
 *
 * Collection starts when this composable enters the composition and restarts
 * with a new [events] flow, so pass the same instance across recompositions;
 * see [rememberMarkanywhereState]. Apply `flowOn` to [events] to produce them
 * off the main thread.
 *
 * @see Markanywhere
 */
@Composable
public fun Markanywhere(
    events: Flow<SemanticEvent>,
    modifier: Modifier = Modifier,
    style: MarkanywhereStyle = MarkanywhereDefaults.style(),
    components: MarkanywhereComponents = MarkanywhereComponents.Default,
    onLinkClick: ((String) -> Unit)? = null,
    selectable: Boolean = true,
) {
    val state = rememberMarkanywhereState(events)
    Markanywhere(state.document, modifier, style, components, onLinkClick, selectable)
}

/**
 * Adds the blocks of a [document] as items of this lazy list, so that only
 * the visible blocks are composed and only the growing one recomposes while
 * the document streams in.
 *
 * The items read their style and components from the nearest
 * [ProvideMarkanywhere] around the list (the [MarkanywhereDefaults] if there
 * is none). Use the list's `verticalArrangement` to space them, e.g.
 * `Arrangement.spacedBy(style.blockSpacing)`.
 *
 * @param key distinguishes this document's items when the list holds several
 *   documents (e.g. the messages of a chat), `null` when it holds only one.
 */
public fun LazyListScope.markanywhere(
    document: MarkanywhereDocument,
    key: Any? = null,
) {
    items(
        items = document.blocks,
        key = { BlockKey(key, it.id) },
        contentType = { it.contentType }
    ) { block ->
        MarkanywhereBlock(block)
    }
}

/**
 * Provides the [style], [components] and link handling to the markanywhere
 * composables in [content], e.g. to the lazy list items added by [markanywhere].
 */
@Composable
public fun ProvideMarkanywhere(
    style: MarkanywhereStyle = MarkanywhereDefaults.style(),
    components: MarkanywhereComponents = MarkanywhereComponents.Default,
    onLinkClick: ((String) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val context = remember(style, components, onLinkClick) {
        MarkanywhereContext(style, components, onLinkClick)
    }
    CompositionLocalProvider(LocalMarkanywhere provides context, content = content)
}

/**
 * Access to what [ProvideMarkanywhere] provides, for replacement components.
 */
public object Markanywhere {

    /** The current style. */
    public val style: MarkanywhereStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalMarkanywhere.current?.style ?: MarkanywhereDefaults.style()

    /** The current components. */
    public val components: MarkanywhereComponents
        @Composable
        @ReadOnlyComposable
        get() = LocalMarkanywhere.current?.components ?: MarkanywhereComponents.Default

    /** The current link click handler, `null` to open links with the platform's handler. */
    public val onLinkClick: ((String) -> Unit)?
        @Composable
        @ReadOnlyComposable
        get() = LocalMarkanywhere.current?.onLinkClick

}

/**
 * Renders [blocks] in a column spaced by [spacing], e.g. the content of a
 * container block in a replacement component.
 */
@Composable
public fun MarkanywhereBlocks(
    blocks: List<Block>,
    modifier: Modifier = Modifier,
    spacing: Dp = Markanywhere.style.blockSpacing,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        blocks.forEach { block ->
            key(block.id) {
                MarkanywhereBlock(block)
            }
        }
    }
}

/** Renders a single [block] with the current [MarkanywhereComponents]. */
@Composable
public fun MarkanywhereBlock(block: Block) {
    val components = Markanywhere.components
    when (block) {
        is Paragraph -> components.paragraph(block)
        is Heading -> components.heading(block)
        is CodeBlock -> components.codeBlock(block)
        is MathBlock -> components.mathBlock(block)
        is BlockQuote -> components.blockQuote(block)
        is ListBlock -> components.list(block)
        is Table -> components.table(block)
        is ThematicBreak -> components.thematicBreak(block)
        is FrontMatter -> components.frontMatter(block)
        is HtmlBlock -> components.html(block)
    }
}

@Immutable
internal class MarkanywhereContext(
    val style: MarkanywhereStyle,
    val components: MarkanywhereComponents,
    val onLinkClick: ((String) -> Unit)?,
)

internal val LocalMarkanywhere = compositionLocalOf<MarkanywhereContext?> { null }

private data class BlockKey(val document: Any?, val id: Int)

private val Block.contentType: String
    get() = when (this) {
        is Paragraph -> "paragraph"
        is Heading -> "heading"
        is CodeBlock -> "code"
        is MathBlock -> "math"
        is BlockQuote -> "quote"
        is ListBlock -> "list"
        is Table -> "table"
        is ThematicBreak -> "break"
        is FrontMatter -> "frontmatter"
        is HtmlBlock -> "html:$name"
    }
