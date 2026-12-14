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

import com.xemantic.markanywhere.compose.InlineContent.Companion.OBJECT_REPLACEMENT_CHARACTER

/**
 * Dumps this document as an indented outline, one block per line, with
 * inline spans written as HTML-like tags — readable in a failing assertion.
 */
fun MarkanywhereDocument.dump(): String = buildString {
    blocks.forEach { dump(it, indent = "") }
}.trimEnd()

private fun StringBuilder.line(indent: String, text: String) {
    append(indent).append(text).append('\n')
}

private fun StringBuilder.dump(block: Block, indent: String) {
    val nested = "$indent  "
    when (block) {
        is Paragraph -> line(indent, "p: ${block.content.dump()}")
        is Heading -> line(indent, "h${block.level}: ${block.content.dump()}")
        is CodeBlock -> {
            line(indent, "code${block.language?.let { "($it)" } ?: ""}:")
            block.code.lines().forEach { line(nested, "|$it") }
        }
        is MathBlock -> line(indent, "math: ${block.tex}")
        is BlockQuote -> {
            line(indent, "quote")
            block.blocks.forEach { dump(it, nested) }
        }
        is ListBlock -> {
            line(indent, if (block.ordered) "ol start=${block.start}" else "ul")
            block.items.forEach { item ->
                line(nested, when (item.checked) {
                    null -> "-"
                    true -> "- [x]"
                    false -> "- [ ]"
                })
                item.blocks.forEach { dump(it, "$nested  ") }
            }
        }
        is Table -> {
            line(indent, "table columns=${block.columnCount}")
            (block.header + block.body).forEach { row ->
                line(nested, row.cells.joinToString(" | ") { cell ->
                    val name = if (cell.isHeader) "th" else "td"
                    val align = cell.alignment?.let { "(${it.name.lowercase()})" } ?: ""
                    "$name$align: ${cell.content.dump()}"
                })
            }
        }
        is ThematicBreak -> line(indent, "hr")
        is FrontMatter -> {
            line(indent, "frontmatter")
            block.entries.forEach { dump(it, nested) }
        }
        is HtmlBlock -> {
            val attributes = block.attributes.entries.joinToString("") { (name, value) -> " $name=$value" }
            line(indent, "<${block.name}$attributes>")
            block.blocks.forEach { dump(it, nested) }
        }
    }
}

private fun StringBuilder.dump(entry: FrontMatterEntry, indent: String) {
    val head = if (entry.key != null) "${entry.key}:" else "-"
    line(indent, if (entry.value != null) "$head ${entry.value}" else head)
    entry.children.forEach { dump(it, "$indent  ") }
}

/** Writes the content with its spans as tags: `foo <em>bar</em>`. */
fun InlineContent.dump(): String = buildString {
    for (index in 0..text.length) {
        spans.filter { it.end == index && it.style !is InlineStyle.Image }.reversed().forEach {
            append("</").append(it.style.tag()).append('>')
        }
        spans.filter { it.start == index && it.style !is InlineStyle.Image }.forEach {
            append('<').append(it.style.tag()).append(it.style.attributes()).append('>')
        }
        if (index == text.length) break
        val char = text[index]
        val image = spans.firstOrNull { it.start == index && it.style is InlineStyle.Image }
        when {
            image != null -> append("<img").append(image.style.attributes()).append('>')
            char == OBJECT_REPLACEMENT_CHARACTER -> append("<?>")
            char == '\n' -> append("<br>")
            else -> append(char)
        }
    }
}

private fun InlineStyle.tag(): String = when (this) {
    InlineStyle.Emphasis -> "em"
    InlineStyle.Strong -> "strong"
    InlineStyle.Strikethrough -> "del"
    InlineStyle.Underline -> "u"
    InlineStyle.Highlight -> "mark"
    InlineStyle.Superscript -> "sup"
    InlineStyle.Subscript -> "sub"
    InlineStyle.Code -> "code"
    InlineStyle.Math -> "math"
    is InlineStyle.Link -> "a"
    is InlineStyle.Image -> "img"
}

private fun InlineStyle.attributes(): String = when (this) {
    is InlineStyle.Link -> " href=$href" + (title?.let { " title=$it" } ?: "")
    is InlineStyle.Image -> " src=$src alt=$alt" + (title?.let { " title=$it" } ?: "")
    else -> ""
}
