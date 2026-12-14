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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString

/**
 * The composables rendering each kind of [Block], replaceable one by one:
 *
 * ```
 * MarkanywhereComponents.Default.copy(
 *     image = { image, modifier -> AsyncImage(image.src, image.alt, modifier) },
 *     html = { block ->
 *         when (block.name) {
 *             "details" -> MyDetails(block)
 *             else -> MarkanywhereHtmlBlock(block)
 *         }
 *     },
 * )
 * ```
 *
 * A replacement can delegate to the default composable of its kind
 * ([MarkanywhereParagraph], [MarkanywhereCodeBlock], …), and render nested
 * blocks with [MarkanywhereBlocks]. Keep an instance stable (remember it, or
 * hold it in a top-level `val`): every block reads it, so a new instance per
 * recomposition recomposes the whole document.
 *
 * @property image renders an image, laid out as a block when it is alone in
 *   its paragraph, otherwise in a placeholder of
 *   [MarkanywhereStyle.inlineImageSize] within the text. The default renders
 *   the alt text: plug an image loader in here.
 * @property codeHighlighter highlights the code of code blocks, `null` to
 *   render it plain.
 */
@Immutable
public data class MarkanywhereComponents(
    public val paragraph: @Composable (Paragraph) -> Unit = { MarkanywhereParagraph(it) },
    public val heading: @Composable (Heading) -> Unit = { MarkanywhereHeading(it) },
    public val codeBlock: @Composable (CodeBlock) -> Unit = { MarkanywhereCodeBlock(it) },
    public val mathBlock: @Composable (MathBlock) -> Unit = { MarkanywhereMathBlock(it) },
    public val blockQuote: @Composable (BlockQuote) -> Unit = { MarkanywhereBlockQuote(it) },
    public val list: @Composable (ListBlock) -> Unit = { MarkanywhereList(it) },
    public val table: @Composable (Table) -> Unit = { MarkanywhereTable(it) },
    public val thematicBreak: @Composable (ThematicBreak) -> Unit = { MarkanywhereThematicBreak(it) },
    public val frontMatter: @Composable (FrontMatter) -> Unit = { MarkanywhereFrontMatter(it) },
    public val html: @Composable (HtmlBlock) -> Unit = { MarkanywhereHtmlBlock(it) },
    public val image: @Composable (image: InlineStyle.Image, modifier: Modifier) -> Unit = { image, modifier ->
        MarkanywhereImage(image, modifier)
    },
    public val codeHighlighter: CodeHighlighter? = null,
) {

    public companion object {

        /** The default components. */
        public val Default: MarkanywhereComponents = MarkanywhereComponents()

    }

}

/**
 * Highlights the code of a [CodeBlock].
 *
 * Called again as a streamed code block grows, cancelling a call still
 * running for an earlier version; until a call completes, the code block
 * shows the last highlighted version with the rest of the code plain, so
 * highlighting never flashes back to plain text. Switch to a background
 * dispatcher inside if highlighting is expensive.
 */
public fun interface CodeHighlighter {

    /**
     * Returns [code] highlighted, with exactly the text of [code].
     *
     * @param language the language of the code block, if known.
     */
    public suspend fun highlight(code: String, language: String?): AnnotatedString

}
