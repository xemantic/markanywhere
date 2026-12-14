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

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import com.xemantic.markanywhere.compose.InlineContent.Companion.OBJECT_REPLACEMENT_CHARACTER

/**
 * Renders inline [content] as text in [textStyle], with its links clickable
 * and its images in placeholders of [MarkanywhereStyle.inlineImageSize].
 *
 * The [AnnotatedString] is built once per distinct [content], so a block
 * that did not change while the document streams in costs nothing.
 */
@Composable
public fun MarkanywhereText(
    content: InlineContent,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val style = Markanywhere.style
    val components = Markanywhere.components
    val onLinkClick = Markanywhere.onLinkClick
    val text = remember(content, style, onLinkClick) {
        content.toAnnotatedString(style, onLinkClick)
    }
    val images = remember(content, style, components) {
        content.spans.mapNotNull { span ->
            val image = span.style as? InlineStyle.Image ?: return@mapNotNull null
            imageId(span.start) to InlineTextContent(
                Placeholder(
                    width = style.inlineImageSize,
                    height = style.inlineImageSize,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                components.image(image, Modifier.fillMaxSize())
            }
        }.toMap()
    }
    Text(text, modifier, style = textStyle, inlineContent = images)
}

/**
 * Converts this content to an [AnnotatedString] styled by [style], with
 * each link opening through [onLinkClick] (the platform's URI handler when
 * `null`) and each image an inline content placeholder.
 */
internal fun InlineContent.toAnnotatedString(
    style: MarkanywhereStyle,
    onLinkClick: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    // images become inline content, everything else is the text as is: the
    // offsets of the spans stay valid
    var position = 0
    spans.forEach { span ->
        if (span.style is InlineStyle.Image) {
            append(text, position, span.start)
            appendInlineContent(imageId(span.start), OBJECT_REPLACEMENT_CHARACTER.toString())
            position = span.end
        }
    }
    append(text, position, text.length)
    spans.forEach { span ->
        when (val spanStyle = span.style) {
            is InlineStyle.Link -> addLink(
                LinkAnnotation.Url(
                    url = spanStyle.href,
                    styles = style.links,
                    linkInteractionListener = onLinkClick?.let { onClick ->
                        LinkInteractionListener { onClick(spanStyle.href) }
                    }
                ),
                span.start,
                span.end
            )
            is InlineStyle.Image -> {}
            else -> addStyle(spanStyle.toSpanStyle(style), span.start, span.end)
        }
    }
}

private fun InlineStyle.toSpanStyle(style: MarkanywhereStyle): SpanStyle = when (this) {
    InlineStyle.Emphasis -> SpanStyle(fontStyle = FontStyle.Italic)
    InlineStyle.Strong -> SpanStyle(fontWeight = FontWeight.Bold)
    InlineStyle.Strikethrough -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    InlineStyle.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    InlineStyle.Highlight -> style.highlight
    InlineStyle.Superscript -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
    InlineStyle.Subscript -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
    InlineStyle.Code, InlineStyle.Math -> style.inlineCode
    is InlineStyle.Link, is InlineStyle.Image -> SpanStyle()
}

private fun imageId(offset: Int) = "markanywhere:image:$offset"

/** The images of content holding nothing but images (and whitespace), `null` otherwise. */
internal fun InlineContent.imagesOnly(): List<InlineStyle.Image>? {
    val images = spans.mapNotNull { it.style as? InlineStyle.Image }
    if (images.isEmpty()) return null
    val onlyImages = text.all { it == OBJECT_REPLACEMENT_CHARACTER || it == ' ' || it == '\n' }
    return if (onlyImages) images else null
}
