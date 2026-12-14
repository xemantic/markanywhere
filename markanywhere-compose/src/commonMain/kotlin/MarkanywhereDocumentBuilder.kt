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

import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.compose.InlineContent.Companion.OBJECT_REPLACEMENT_CHARACTER
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Builds [MarkanywhereDocument] snapshots from a stream of [SemanticEvent]s,
 * one event at a time.
 *
 * [snapshot] can be taken after any event. Snapshots share structure: a
 * block that closed before the previous snapshot is returned as the very same
 * instance, and only the blocks on the open end of the document (the open
 * block and its open ancestors) are rebuilt, so the cost of a snapshot does
 * not grow with the length of the document.
 *
 * The event stream must be balanced (every mark closed by an unmark, in LIFO
 * order) — the invariant of every markanywhere producer. Marks with no
 * Markdown equivalent degrade instead of failing: an unknown block element
 * becomes an [HtmlBlock], an unknown inline element passes its content
 * through, and the content of `<script>`, `<style>`, `<head>`, `<svg>` and
 * the like is dropped.
 *
 * Not thread-safe: feed and snapshot it from one coroutine.
 */
public class MarkanywhereDocumentBuilder {

    private var nextId = 0
    private val root = RootNode()
    private val frames = ArrayDeque<Frame>().apply {
        addLast(Frame(FlowSink(root), root))
    }
    // depth inside a dropped subtree (e.g. a <script>), 0 outside of one
    private var skipDepth = 0
    private var isComplete = false
    private var snapshot: MarkanywhereDocument? = null

    /**
     * Applies the next [event] of the stream.
     *
     * @throws IllegalStateException after [complete].
     */
    public fun accept(event: SemanticEvent) {
        check(!isComplete) { "The document is already complete" }
        if (skipDepth > 0) {
            when (event) {
                is SemanticEvent.Mark -> skipDepth++
                is SemanticEvent.Unmark -> skipDepth--
                is SemanticEvent.Text -> {}
            }
            return
        }
        snapshot = null
        // Everything an event can change is either on the open path right
        // now or created by the event itself, so invalidating the open path
        // before applying it keeps every closed block's cached snapshot.
        frames.forEach { it.node?.invalidate() }
        when (event) {
            is SemanticEvent.Text -> onText(event.text)
            is SemanticEvent.Mark -> onMark(event)
            is SemanticEvent.Unmark -> onUnmark()
        }
    }

    /** Marks the end of the stream: the next [snapshot] is [MarkanywhereDocument.isComplete]. */
    public fun complete() {
        isComplete = true
        snapshot = null
    }

    /** Returns the document as built so far. */
    public fun snapshot(): MarkanywhereDocument = snapshot ?: MarkanywhereDocument(
        blocks = root.get(),
        isComplete = isComplete
    ).also { snapshot = it }

    private fun newId() = nextId++

    private fun push(sink: Sink, node: Cached<*>? = null, onClose: (() -> Unit)? = null) {
        frames.addLast(Frame(sink, node, onClose))
    }

    private fun onText(text: String) {
        when (val sink = frames.last().sink) {
            is InlineSink -> sink.content.append(text)
            is FlowSink -> {
                // inter-block whitespace (`\n` between HTML tags) is structural
                if (sink.flow.implicit != null || !text.all { it.isCollapsible() }) {
                    sink.flow.implicitParagraph(::newId).content.append(text)
                }
            }
            is RawSink -> sink.text.append(text)
            is FrontMatterSink -> sink.node.text(text)
            is ListSink, is TableSink, is RowSink, IgnoreSink -> {}
        }
    }

    private fun onUnmark() {
        // the root frame never closes, whatever a broken stream sends
        if (frames.size == 1) return
        frames.removeLast().onClose?.invoke()
    }

    private fun onMark(mark: SemanticEvent.Mark) {
        if (mark.name in DROPPED_ELEMENTS) {
            skipDepth = 1
            return
        }
        when (val sink = frames.last().sink) {
            is FlowSink -> onMarkInFlow(sink.flow, mark)
            is InlineSink -> onMarkInline(sink.content, mark)
            is RawSink -> {
                // <pre><code class="language-kotlin">
                if (mark.name == "code" && sink.code != null && sink.code.language == null) {
                    sink.code.language = mark.language()
                }
                push(sink)
            }
            is ListSink -> onMarkInList(sink.list, mark)
            is TableSink -> onMarkInTable(sink.table, mark)
            is RowSink -> onMarkInRow(sink.row, mark)
            is FrontMatterSink -> {
                sink.node.open(mark)
                push(sink, onClose = sink.node::close)
            }
            IgnoreSink -> push(IgnoreSink)
        }
    }

    private fun onMarkInFlow(flow: FlowNode<*>, mark: SemanticEvent.Mark) {
        val name = mark.name
        when {
            name == "p" -> openInlineBlock(flow, level = null)
            name.isHeading() -> openInlineBlock(flow, level = name[1] - '0')
            name == "pre" -> {
                val node = CodeNode(newId())
                flow.add(node)
                push(RawSink(node.code, node), node)
            }
            name == "math" && mark["display"] == "block" -> {
                val node = MathNode(newId())
                flow.add(node)
                push(RawSink(node.tex, code = null), node)
            }
            name == "blockquote" -> openFlow(flow, QuoteNode(newId()))
            name == "ul" || name == "ol" || name == "menu" -> {
                val node = ListNode(
                    id = newId(),
                    ordered = name == "ol",
                    start = mark["start"]?.trim()?.toIntOrNull() ?: 1
                )
                flow.add(node)
                push(ListSink(node), node)
            }
            name == "table" -> {
                val node = TableNode(newId())
                flow.add(node)
                push(TableSink(node), node)
            }
            name == "hr" -> {
                flow.add(BreakNode(newId()))
                push(IgnoreSink)
            }
            name == "frontmatter" -> {
                val node = FrontMatterNode(newId())
                flow.add(node)
                push(FrontMatterSink(node), node)
            }
            name == "input" && flow is ItemNode && mark.isCheckbox() -> {
                flow.markTask(mark, inFirstParagraph = false)
                push(IgnoreSink)
            }
            name in TRANSPARENT_ELEMENTS -> push(FlowSink(flow))
            name in INLINE_ELEMENTS -> {
                val paragraph = flow.implicitParagraph(::newId)
                onMarkInline(paragraph.content, mark, item = flow as? ItemNode)
            }
            else -> openFlow(flow, HtmlNode(newId(), name, mark.attributes))
        }
    }

    private fun onMarkInline(
        content: InlineBuilder,
        mark: SemanticEvent.Mark,
        item: ItemNode? = itemOfParagraph()
    ) {
        val name = mark.name
        val style = mark.inlineStyle()
        when {
            name == "br" -> {
                content.lineBreak()
                push(IgnoreSink)
            }
            name == "img" -> {
                content.image(
                    InlineStyle.Image(
                        src = mark["src"] ?: "",
                        alt = mark["alt"] ?: "",
                        title = mark["title"]
                    )
                )
                push(IgnoreSink)
            }
            name == "input" -> {
                // a task list checkbox at the start of a loose item's paragraph
                if (item != null && mark.isCheckbox() && content.isEmpty()) item.markTask(mark, inFirstParagraph = true)
                push(IgnoreSink)
            }
            style != null -> {
                val span = content.open(style)
                push(InlineSink(content), onClose = { content.close(span) })
            }
            name in INLINE_ELEMENTS -> push(InlineSink(content))
            // a block element where only inline content can go (a <p> in a
            // table cell, a <div> in a heading) breaks the line around it
            else -> {
                content.blockBoundary()
                push(InlineSink(content), onClose = content::blockBoundary)
            }
        }
    }

    private fun onMarkInList(list: ListNode, mark: SemanticEvent.Mark) {
        if (mark.name == "li") {
            val item = ItemNode(newId())
            list.items += item
            push(FlowSink(item), item, onClose = item::closeImplicit)
        } else {
            push(ListSink(list))
        }
    }

    private fun onMarkInTable(table: TableNode, mark: SemanticEvent.Mark) {
        when (mark.name) {
            "thead" -> {
                table.inHeader = true
                push(TableSink(table), onClose = { table.inHeader = false })
            }
            "tr" -> {
                val row = RowNode(newId())
                if (table.inHeader) table.header += row else table.body += row
                push(RowSink(row), row)
            }
            "caption", "colgroup" -> skipDepth = 1
            else -> push(TableSink(table))
        }
    }

    private fun onMarkInRow(row: RowNode, mark: SemanticEvent.Mark) {
        if (mark.name == "td" || mark.name == "th") {
            val cell = CellBuilder(
                isHeader = mark.name == "th",
                alignment = mark.cellAlignment()
            )
            row.cells += cell
            push(InlineSink(cell.content))
        } else {
            push(RowSink(row))
        }
    }

    private fun openInlineBlock(flow: FlowNode<*>, level: Int?) {
        val node = InlineNode(newId(), level)
        flow.add(node)
        push(InlineSink(node.content), node)
    }

    private fun openFlow(parent: FlowNode<*>, node: BlockFlowNode) {
        parent.add(node)
        push(FlowSink(node), node, onClose = node::closeImplicit)
    }

    // the list item whose paragraph is open on top of the stack, if any
    private fun itemOfParagraph(): ItemNode? {
        val paragraph = frames.lastOrNull { it.node != null } ?: return null
        val index = frames.lastIndexOf(paragraph)
        if (paragraph.node !is InlineNode || index == 0) return null
        return (frames[index - 1].sink as? FlowSink)?.flow as? ItemNode
    }

}

/**
 * Collects this flow into the complete [MarkanywhereDocument] it describes.
 */
public suspend fun Flow<SemanticEvent>.toMarkanywhereDocument(): MarkanywhereDocument {
    val builder = MarkanywhereDocumentBuilder()
    collect { builder.accept(it) }
    builder.complete()
    return builder.snapshot()
}

/**
 * Streams a [MarkanywhereDocument] snapshot after every event of this flow,
 * ending with the complete document.
 *
 * Snapshots share structure (see [MarkanywhereDocumentBuilder]), so a
 * consumer may keep them all. To render a stream, prefer
 * [rememberMarkanywhereState], which publishes at most one snapshot per frame.
 */
public fun Flow<SemanticEvent>.asMarkanywhereDocuments(): Flow<MarkanywhereDocument> = flow {
    val builder = MarkanywhereDocumentBuilder()
    collect {
        builder.accept(it)
        emit(builder.snapshot())
    }
    builder.complete()
    emit(builder.snapshot())
}

// --- frames: one per open mark ---

private class Frame(
    // where content arriving inside the mark goes
    val sink: Sink,
    // the node the mark opened, if any, invalidated while it is open
    val node: Cached<*>?,
    val onClose: (() -> Unit)? = null,
)

private sealed interface Sink
private class FlowSink(val flow: FlowNode<*>) : Sink
private class InlineSink(val content: InlineBuilder) : Sink
private class RawSink(val text: StringBuilder, val code: CodeNode?) : Sink
private class ListSink(val list: ListNode) : Sink
private class TableSink(val table: TableNode) : Sink
private class RowSink(val row: RowNode) : Sink
private class FrontMatterSink(val node: FrontMatterNode) : Sink
private data object IgnoreSink : Sink

// --- nodes: the mutable document, each caching its immutable snapshot ---

private abstract class Cached<T : Any> {
    private var value: T? = null
    fun get(): T = value ?: build().also { value = it }
    open fun invalidate() {
        value = null
    }
    protected abstract fun build(): T
}

private abstract class FlowNode<T : Any> : Cached<T>() {

    private val children = mutableListOf<Cached<out Block>>()

    // the paragraph loose text and inline elements flow into, e.g. the text
    // of an item of a list the parser did not wrap in <p>
    var implicit: InlineNode? = null
        private set

    fun add(node: Cached<out Block>) {
        closeImplicit()
        children += node
    }

    fun implicitParagraph(newId: () -> Int): InlineNode = implicit ?: InlineNode(newId(), level = null).also {
        children += it
        implicit = it
    }

    fun closeImplicit() {
        implicit = null
    }

    fun childCount(): Int = children.size

    override fun invalidate() {
        super.invalidate()
        implicit?.invalidate()
    }

    protected fun blocks(): List<Block> = children.mapNotNull { node ->
        node.get().takeUnless { it.isEmptyInline() }
    }

}

private class RootNode : FlowNode<List<Block>>() {
    override fun build(): List<Block> = blocks()
}

private abstract class BlockFlowNode : FlowNode<Block>()

private class QuoteNode(val id: Int) : BlockFlowNode() {
    override fun build() = BlockQuote(id, blocks())
}

private class HtmlNode(
    val id: Int,
    val name: String,
    val attributes: Map<String, String>,
) : BlockFlowNode() {
    override fun build() = HtmlBlock(id, name, attributes, blocks())
}

private class ItemNode(val id: Int) : FlowNode<ListItem>() {

    var checked: Boolean? = null

    // only a checkbox before any content of the item makes it a task: the
    // first thing in it, or in its first paragraph (a GFM `- [ ] task`)
    fun markTask(mark: SemanticEvent.Mark, inFirstParagraph: Boolean) {
        if (checked == null && childCount() == if (inFirstParagraph) 1 else 0) {
            checked = "checked" in mark.attributes
        }
    }

    override fun build() = ListItem(id, checked, blocks())

}

private class InlineNode(val id: Int, val level: Int?) : Cached<Block>() {
    val content = InlineBuilder()
    override fun build(): Block = if (level == null) {
        Paragraph(id, content.build())
    } else {
        Heading(id, level, content.build())
    }
}

private class CodeNode(val id: Int) : Cached<Block>() {
    val code = StringBuilder()
    var language: String? = null
    override fun build() = CodeBlock(id, code.toString().removeSuffix("\n"), language)
}

private class MathNode(val id: Int) : Cached<Block>() {
    val tex = StringBuilder()
    override fun build() = MathBlock(id, tex.toString().trim())
}

private class BreakNode(val id: Int) : Cached<Block>() {
    override fun build() = ThematicBreak(id)
}

private class ListNode(val id: Int, val ordered: Boolean, val start: Int) : Cached<Block>() {
    val items = mutableListOf<ItemNode>()
    override fun build() = ListBlock(id, ordered, start, items.map { it.get() })
}

private class TableNode(val id: Int) : Cached<Block>() {

    val header = mutableListOf<RowNode>()
    val body = mutableListOf<RowNode>()
    var inHeader = false

    override fun build(): Table {
        var headerRows = header.map { it.get() }
        var bodyRows = body.map { it.get() }
        // an HTML table with no <thead> whose first row is all <th>
        if (headerRows.isEmpty() && bodyRows.firstOrNull()?.isAllHeader() == true) {
            headerRows = bodyRows.take(1)
            bodyRows = bodyRows.drop(1)
        }
        return Table(
            id = id,
            columnCount = (headerRows + bodyRows).maxOfOrNull { it.cells.size } ?: 0,
            header = headerRows,
            body = bodyRows
        )
    }

}

private class RowNode(val id: Int) : Cached<TableRow>() {
    val cells = mutableListOf<CellBuilder>()
    override fun build() = TableRow(id, cells.map {
        TableCell(it.content.build(), it.isHeader, it.alignment)
    })
}

private class CellBuilder(val isHeader: Boolean, val alignment: CellAlignment?) {
    val content = InlineBuilder()
}

private class FrontMatterNode(val id: Int) : Cached<Block>() {

    private val entries = mutableListOf<EntryBuilder>()
    private val open = ArrayDeque<EntryBuilder?>()

    fun open(mark: SemanticEvent.Mark) {
        val entry = when (mark.name) {
            "entry", "item" -> EntryBuilder(key = if (mark.name == "entry") mark["key"] ?: "" else null)
            // any other mark is transparent to the YAML structure
            else -> null
        }
        if (entry != null) {
            val parent = open.lastOrNull { it != null }
            if (parent != null) parent.children += entry else entries += entry
        }
        open.addLast(entry)
    }

    fun close() {
        open.removeLastOrNull()
    }

    // text outside of every entry (a line outside the YAML subset) is dropped
    fun text(text: String) {
        open.lastOrNull { it != null }?.value?.append(text)
    }

    override fun build() = FrontMatter(id, entries.map { it.build() })

}

private class EntryBuilder(val key: String?) {
    val value = StringBuilder()
    val children = mutableListOf<EntryBuilder>()
    fun build(): FrontMatterEntry = FrontMatterEntry(
        key = key,
        value = if (children.isEmpty()) value.toString() else null,
        children = children.map { it.build() }
    )
}

/**
 * Accumulates inline content: text with whitespace collapsed as in HTML,
 * and spans over it, kept open (reaching the current end) until closed.
 */
private class InlineBuilder {

    private class OpenSpan(val start: Int, val style: InlineStyle) {
        var end = -1
    }

    private val text = StringBuilder()
    private val spans = mutableListOf<OpenSpan>()
    // inside code or math, whitespace is kept
    private var verbatimDepth = 0

    fun isEmpty(): Boolean = text.isEmpty()

    fun append(value: String) {
        for (c in value) {
            when {
                verbatimDepth > 0 -> text.append(if (c == '\n' || c == '\r') ' ' else c)
                c.isCollapsible() -> {
                    if (text.isNotEmpty() && !text.last().isCollapsible()) text.append(' ')
                }
                else -> text.append(c)
            }
        }
    }

    fun lineBreak() {
        if (text.isNotEmpty() && text.last() == ' ') text.setLength(text.length - 1)
        text.append('\n')
    }

    fun blockBoundary() {
        if (text.isNotEmpty() && text.last() != '\n') lineBreak()
    }

    fun image(style: InlineStyle.Image) {
        text.append(OBJECT_REPLACEMENT_CHARACTER)
        spans += OpenSpan(text.length - 1, style).also { it.end = text.length }
    }

    fun open(style: InlineStyle): Any {
        if (style.isVerbatim()) verbatimDepth++
        return OpenSpan(text.length, style).also { spans += it }
    }

    fun close(span: Any) {
        span as OpenSpan
        span.end = text.length
        if (span.style.isVerbatim()) verbatimDepth--
    }

    fun build(): InlineContent {
        var length = text.length
        // trailing whitespace is invisible, and would flicker while streaming
        while (length > 0 && text[length - 1].isCollapsible()) length--
        if (length == 0 && spans.isEmpty()) return InlineContent.EMPTY
        return InlineContent(
            text = text.substring(0, length),
            spans = spans.mapNotNull { span ->
                val end = minOf(if (span.end < 0) length else span.end, length)
                if (end > span.start) InlineSpan(span.start, end, span.style) else null
            }
        )
    }

}

// --- event classification ---

// elements whose content is not rendered
private val DROPPED_ELEMENTS = setOf(
    "head", "script", "style", "template", "noscript", "svg", "doctype",
)

// structural elements whose content is laid out as if they were absent
private val TRANSPARENT_ELEMENTS = setOf("html", "body")

// HTML phrasing content laid out inline
private val INLINE_ELEMENTS = setOf(
    "a", "abbr", "b", "bdi", "bdo", "br", "button", "cite", "code", "data",
    "del", "dfn", "em", "i", "img", "input", "ins", "kbd", "label", "mark",
    "math", "q", "s", "samp", "select", "small", "span", "strike", "strong",
    "sub", "sup", "time", "tt", "u", "var", "wbr",
)

private fun SemanticEvent.Mark.inlineStyle(): InlineStyle? = when (name) {
    "em", "i", "cite", "dfn", "var" -> InlineStyle.Emphasis
    "strong", "b" -> InlineStyle.Strong
    "del", "s", "strike" -> InlineStyle.Strikethrough
    "u", "ins" -> InlineStyle.Underline
    "mark" -> InlineStyle.Highlight
    "sup" -> InlineStyle.Superscript
    "sub" -> InlineStyle.Subscript
    "code", "kbd", "samp", "tt" -> InlineStyle.Code
    "math" -> InlineStyle.Math
    "a" -> this["href"]?.let { InlineStyle.Link(href = it, title = this["title"]) }
    else -> null
}

private fun InlineStyle.isVerbatim() = this == InlineStyle.Code || this == InlineStyle.Math

private fun SemanticEvent.Mark.language(): String? = this["class"]
    ?.split(' ')
    ?.firstOrNull { it.startsWith("language-") }
    ?.removePrefix("language-")
    ?.takeIf { it.isNotEmpty() }

private fun SemanticEvent.Mark.isCheckbox() = this["type"]?.lowercase() == "checkbox"

private fun SemanticEvent.Mark.cellAlignment(): CellAlignment? = when (this["align"]?.lowercase()) {
    "left" -> CellAlignment.LEFT
    "center" -> CellAlignment.CENTER
    "right" -> CellAlignment.RIGHT
    else -> null
}

private fun String.isHeading() = length == 2 && this[0] == 'h' && this[1] in '1'..'6'

private fun TableRow.isAllHeader() = cells.isNotEmpty() && cells.all { it.isHeader }

private fun Block.isEmptyInline() = when (this) {
    is Paragraph -> content == InlineContent.EMPTY
    is Heading -> content == InlineContent.EMPTY
    else -> false
}

// HTML whitespace, collapsed in inline content; NBSP is content
private fun Char.isCollapsible() = this == ' ' || this == '\n' || this == '\t' || this == '\r' || this == '\u000C'
