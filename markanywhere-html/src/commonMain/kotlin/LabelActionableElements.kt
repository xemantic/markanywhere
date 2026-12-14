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

package com.xemantic.markanywhere.html

import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.SemanticEvent.*
import com.xemantic.markanywhere.dump.AccessibilityAnnotations
import com.xemantic.markanywhere.html.spec.HTML_VOID_ELEMENTS
import com.xemantic.markanywhere.html.spec.isHtmlBlank
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Gives an actionable element — or a heading — that would otherwise render with
 * **no label** one taken from its accessible name, so a link or button never
 * reaches the output as a bare `[](…)`, nor a heading as a bare `#`.
 *
 * A control whose only content is an icon is everywhere on the modern web, and
 * the pieces that carry its name — a `title` on an inner `<div>`, an
 * `aria-label`, an icon font's class — are exactly the ones [simplifyHtml]
 * strips. Hacker News renders thirty upvote arrows as
 * `<a href="vote?…"><div class="votearrow" title="upvote"></div></a>`: without
 * this operator every one of them becomes an actionable ref with nothing saying
 * what it does.
 *
 * A *control* is decided by what the element is, not by its tag name (see
 * [isControl]): a link, button or `<summary>`; anything with an interactive
 * ARIA role that takes its name from its content (`option`, `menuitem`, `tab`,
 * `switch`, …); and anything the capture found actionable — it carries an
 * [AccessibilityAnnotations.REF] — unless its content is not where its name
 * goes (a void element, a field whose content is its value, a container of
 * options or rows). A combobox suggestion `<li role="option">` whose visible
 * text is `aria-hidden` and whose only name is `aria-label` would otherwise
 * reach the output empty, and an empty list item vanishes with its ref. An
 * `<a>` without `href` is a placeholder, not a link, and counts only when it
 * carries a ref kept under [refMode].
 *
 * For each control the operator holds the subtree only until
 * the question is settled: the first child that would render as a label releases
 * everything held so far and the rest of the control streams through untouched
 * (for the common text-labelled link that is the first text node). Only a
 * control that shows no label all the way to its close is held whole — bounded:
 * one control's subtree at a time, the same pre-pass shape [encodeActionableRefs]
 * uses for links. For that control the operator inserts a label as the element's
 * first child, in this order:
 *
 * 1. the element's own `aria-label`, then its own `title`;
 * 2. the first `aria-label` / `title` on any descendant (the Hacker News shape);
 * 3. failing both, [GRAPHIC_PLACEHOLDER_ALT] as an `img` — but only when the
 *    subtree actually holds a graphic *that is about to vanish*, i.e. under
 *    [SvgMode.RESOLVE]; under [SvgMode.PRESERVE] the graphic survives and
 *    speaks for itself. Clicking a picture means something even
 *    when nothing names it, while a control holding no graphic and no name has
 *    nothing to report, and inventing a label would be worse than leaving the
 *    empty link visible for what it is.
 *
 * "Would render as a label" means non-blank text, an `img` with a non-blank
 * `alt`, or an `<svg>` carrying an `aria-label` or a `<title>` child — exactly
 * the names [resolveInlineGraphics] turns into a labelled `img` downstream. An
 * svg named only by a `title` *attribute* does not count: that name is read by
 * rule 2 and inserted here, since downstream it would vanish with the graphic.
 * A control that already has one is emitted verbatim: the BBC follow button
 * (`<button aria-label="Follow BBC on x"><svg/></button>`) keeps its own label
 * and its decorative icon still vanishes, and the many links that pair a text
 * label with a decorative chevron never sprout a placeholder.
 *
 * Controls nest (a card link holding an icon-only button, a `<summary>` with a
 * button in it), and each is judged on its own: an inner control is held and
 * labelled by the same rules, and the label inserted into it is content of the
 * enclosing control too, which therefore needs none of its own.
 *
 * A **heading** — and a table header or cell, also named from its content
 * — is held and named the same way, but only from its **own** `aria-label`,
 * then `title` (accname step 2I), which [simplifyHtml] strips: `<h1 title="Back
 * to Bing search">` holding only a CSS-background logo would otherwise render as
 * a bare `#` (issue #177). Rule 2 does not apply: a descendant's name on a
 * heading is a badge's status, an abbreviation's expansion or an image's
 * tooltip (`<h3><span aria-label="3 new">`), not a section title — an empty
 * control is a ref that says nothing about what it does, an empty heading is
 * only an empty heading. Nor does rule 3: the placeholder says "a picture to
 * click", and a heading is not clicked. All this holds for a heading or cell
 * that is not itself a control: an actionable one (an SPA router's focusable
 * `<h1 tabindex="-1">`, which carries a ref, or a sortable `<th>`) is labelled
 * by the control rules, so it never renders empty. The name inserted into a
 * heading is content of a control around it — the Bing logo link `<a><h1 title>` is labelled once, by
 * its heading, rather than getting a second copy of the name beside it. Not so
 * for a cell: the renderer moves a cell out of a link, so nothing inside one —
 * its text, its inserted name, a label inserted into a control in it — labels
 * a control around it. A heading or cell *role* counts only where
 * [simplifyHtml] promotes it ([BlockRoleContext]), never in running text, where
 * the name would be flattened into the paragraph.
 *
 * The other way round, a control's own name — or its placeholder — goes
 * **into** an empty heading it wraps rather than beside it (`<a title="Home">
 * <h1></h1></a>` → `# Home`), unless the heading belongs to a control nested in
 * between; a rule-2 name stays beside it, for the reason above, and nothing is
 * written into a cell. A control's own `aria-label` is its accessible name
 * ahead of anything its content says (accname step 2C), so it also wins over
 * the `title` of an empty heading inside it — which still names the heading
 * when the control turns out to show a label of its own.
 *
 * A nested control's placeholder is no name for a heading around it, which is
 * still named by its own `title` (`<h2 title="Docs"><a><svg/></a></h2>` keeps
 * "Docs"); for a control around it, like any inserted label, it is content.
 *
 * Runs **after** [resolveIcons] and [applyAccessibility] (so an icon font has
 * already become emoji text and hidden subtrees are gone — neither should be
 * read as a label) and **before** [resolveInlineGraphics] (which drops a
 * nameless `<svg>`, the very evidence rule 3 needs) and before [simplifyHtml]
 * (which strips the `title` rule 2 reads).
 */
public fun Flow<SemanticEvent>.labelActionableElements(
    svgMode: SvgMode = SvgMode.RESOLVE,
    refMode: RefMode = RefMode.ENCODE,
): Flow<SemanticEvent> = flow {
    // One frame per open control, heading or cell, innermost last. An event
    // arriving inside one is offered to the innermost frame; a frame that has
    // shown its label passes events on to the frame below (or downstream when
    // it is the outermost), one that has not holds them until it is settled.
    // Every heading is held too, until its first label — bounded by the one
    // heading, and released at its first text for the common one with text.
    val frames = ArrayDeque<NamedElement>()
    // Whether a heading or cell role is promoted, read as simplifyHtml reads it.
    val displays = CapturedDisplayReader()
    val blockRoles = BlockRoleContext()

    // Holds an event in the innermost unsettled frame at or below [level]
    // without letting it settle anything: a cell's content, which the
    // renderer moves out of a link around the cell.
    suspend fun hold(event: SemanticEvent, level: Int) {
        val holder = (level downTo 0).firstOrNull { !frames[it].settled }
        if (holder == null) emit(event) else frames[holder].buffer += event
    }

    suspend fun pass(event: SemanticEvent, level: Int) {
        if (level < 0) {
            emit(event)
            return
        }
        val frame = frames[level]
        when {
            frame.settled -> if (frame.kind == CELL) hold(event, level - 1) else pass(event, level - 1)
            frame.kind != CONTROL && event.isGraphicPlaceholder() -> frame.buffer.add(event)
            event.rendersALabel() -> {
                frame.settled = true
                val held = frame.releasedBuffer()
                frame.buffer.clear()
                frame.deferred.clear()
                if (frame.kind == CELL) {
                    held.forEach { hold(it, level - 1) }
                    hold(event, level - 1)
                } else {
                    held.forEach { pass(it, level - 1) }
                    pass(event, level - 1)
                }
            }
            else -> frame.buffer.add(event)
        }
    }

    // Hands the events of an unlabelled frame that has just closed on to the
    // frame below — a cell's to the first unsettled one as held content that
    // labels nothing, since the renderer moves a cell out of a link.
    suspend fun release(closed: NamedElement) {
        if (closed.settled) {
            closed.buffer.forEach {
                if (closed.kind == CELL) hold(it, frames.lastIndex) else pass(it, frames.lastIndex)
            }
            return
        }
        val parent = frames.lastOrNull()
        val ownName = closed.open.accessibleName()
        when {
            closed.kind == HEADING && ownName != null && parent?.namesHeadingsInside() == true -> {
                // The control's aria-label names this heading, unless the
                // control shows a label after all — then the heading's own does.
                parent.deferred += DeferredName(parent.buffer.size, ownName)
                closed.buffer.forEach { pass(it, frames.lastIndex) }
            }
            closed.kind == CELL -> withLabel(closed, svgMode, refMode).forEach { hold(it, frames.lastIndex) }
            else -> withLabel(closed, svgMode, refMode).forEach { pass(it, frames.lastIndex) }
        }
    }

    collect { event ->
        when (event) {
            is Mark -> {
                val kind = event.namedKind(refMode, blockRoles.open(event, displays.open(event)))
                if (kind != null) {
                    frames.addLast(NamedElement(event, kind))
                    return@collect
                }
            }
            is Unmark -> {
                displays.close()
                blockRoles.close()
            }
            is Text -> { /* no element */ }
        }
        val top = frames.lastOrNull()
        if (top == null) {
            emit(event)
            return@collect
        }
        when (event) {
            is Mark -> top.depth++
            is Unmark -> top.depth--
            else -> { /* text does not nest */ }
        }
        if (top.depth > 0) {
            pass(event, frames.lastIndex)
            return@collect
        }
        // The element's own close settles it.
        frames.removeLast()
        if (top.settled) {
            pass(event, frames.lastIndex)
        } else {
            top.buffer.add(event)
            release(top)
        }
    }
    // Elements unclosed at end-of-stream (synthetic edge): flush what we have,
    // innermost first so its events reach the enclosing frame's buffer.
    while (frames.isNotEmpty()) {
        release(frames.removeLast())
    }
}

/**
 * An open element this operator names — a control, a heading or a cell — and
 * what it has held back so far. Only a control is given the
 * [GRAPHIC_PLACEHOLDER_ALT] for a nameless graphic, or a name from a
 * descendant.
 */
private class NamedElement(val open: Mark, val kind: NamedKind) {
    val buffer = mutableListOf<SemanticEvent>(open)
    var depth = 1 // nesting depth inside the element, 1 = its own open mark
    var settled = false // the element has shown a label: nothing left to hold
    val deferred = mutableListOf<DeferredName>() // empty headings left to this control's aria-label

    /** Whether this is a control whose `aria-label` names an empty heading inside it. */
    fun namesHeadingsInside(): Boolean =
        kind == CONTROL && !settled && open["aria-label"]?.trim()?.isNotEmpty() == true

    /** The buffer as released by a label of the element's own: every deferred heading named after all. */
    fun releasedBuffer(): List<SemanticEvent> = deferred
        .sortedByDescending { it.index }
        .fold(buffer.toList()) { events, it -> events.inserting(it.index + 1, listOf(Text(it.name))) }
}

/** The own [name] of an empty heading whose open mark is at [index] of a control's buffer. */
private class DeferredName(val index: Int, val name: String)

private fun List<SemanticEvent>.inserting(index: Int, events: List<SemanticEvent>): List<SemanticEvent> =
    take(index) + events + drop(index)

/** What an element this operator names is, which decides the rules it is named by. */
private enum class NamedKind { CONTROL, HEADING, CELL }

private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
private val CELL_TAGS = setOf("th", "td")

/** The roles [simplifyHtml] promotes to a table header or cell. */
private val CELL_ROLES = setOf("columnheader", "rowheader", "cell", "gridcell")

/**
 * What this element is to this operator, if anything: a control ([isControl])
 * first, whatever its tag — a focusable heading or a clickable cell must never
 * render with an empty label, so it keeps the control rules (a descendant's
 * name, the placeholder); otherwise a heading or cell — by its tag, unless a
 * `presentation` role that holds has [simplifyHtml] unwrap it, or by a heading
 * or cell role on a generic container where [BlockRoleContext] says simplify
 * promotes it ([promotesBlockRole]; on an `<li>` the role stays a list item's,
 * in a paragraph it is flattened into the text).
 */
private fun Mark.namedKind(refMode: RefMode, promotesBlockRole: Boolean): NamedKind? = when {
    isControl(refMode) -> CONTROL
    name in HEADING_TAGS && !hasPresentationalRole() -> HEADING
    name in CELL_TAGS && !hasPresentationalRole() -> CELL
    promotesBlockRole && explicitRole() == "heading" -> HEADING
    promotesBlockRole && explicitRole() in CELL_ROLES -> CELL
    else -> null
}

/** Elements whose whole point is to be activated by the reader. */
private val ACTIONABLE_TAGS = setOf("a", "button", "summary")

/**
 * The interactive ARIA roles whose accessible name is computed from their
 * content (WAI-ARIA 1.2 "name from: contents"): for these, writing the name as
 * content is what a screen reader would read anyway. An element carrying one
 * is a control whatever its tag.
 */
private val INTERACTIVE_NAME_FROM_CONTENT_ROLES = setOf(
    "button", "link", "option", "menuitem", "menuitemcheckbox", "menuitemradio",
    "tab", "checkbox", "radio", "switch", "treeitem", "gridcell",
)

/**
 * The roles a ref-bearing element may carry and still be named from its
 * content: the interactive ones, the non-interactive "name from: contents"
 * roles, and the roles that say nothing about the element at all.
 */
private val CONTENT_NAMED_ROLES = INTERACTIVE_NAME_FROM_CONTENT_ROLES + setOf(
    "cell", "columnheader", "rowheader", "row", "heading", "tooltip",
    "generic", "presentation", "none",
)

/**
 * Elements whose content is not where their name goes, even when the capture
 * found them actionable — mostly because their implicit role is not named from
 * content: a field's content is its value; a container's content is its
 * options, items or rows; a landmark, section, form or dialog *holds* the
 * page's controls (a focusable `<main tabindex="-1">` carries a ref, and the
 * name of the search box inside it must not be written into it); an embedded
 * document or graphic is its own thing. A name written there would read as a
 * value or an item.
 */
private val NOT_CONTENT_NAMED_TAGS = setOf(
    "select", "textarea", "optgroup", "datalist",
    "ul", "ol", "menu", "dl",
    "table", "thead", "tbody", "tfoot", "tr", "colgroup",
    "html", "body", "main", "nav", "section", "article", "aside",
    "header", "footer", "search", "address", "hgroup", "blockquote",
    "form", "fieldset", "dialog", "details", "figure",
    "iframe", "frame", "object", "video", "audio", "canvas", "picture",
    "svg", "math", "template",
)

/**
 * Whether this element is a control this operator labels — see the operator's
 * KDoc. An explicit `role` is read here; an element without one is judged by
 * its tag, whose implicit role [NOT_CONTENT_NAMED_TAGS] and
 * [HTML_VOID_ELEMENTS] exclude where it is not named from content. The tag
 * wins over an explicit role too: a name written into a `<select>` or a
 * `<main>` is wrong whatever role the author gave it.
 *
 * An `<a>` without `href` is a placeholder, not a link, and [simplifyHtml]
 * unwraps it whatever its role — a label inserted into it would be left behind
 * as stray text, or as a `![:svg:]()` pointing at nothing — unless the capture
 * found it actionable anyway (a scripted control carrying a ref), which keeps
 * it a link — under [RefMode.ENCODE] only: [RefMode.STRIP] drops the ref, and
 * simplify then unwraps the placeholder like any other.
 */
internal fun Mark.isControl(refMode: RefMode): Boolean {
    if (name == "a" && !isHyperlink()) {
        return refMode == RefMode.ENCODE && AccessibilityAnnotations.REF in attributes
    }
    if (name in ACTIONABLE_TAGS) return true
    if (!mayHoldItsName()) return false
    val role = explicitRole()
    return role in INTERACTIVE_NAME_FROM_CONTENT_ROLES ||
        (this[AccessibilityAnnotations.REF] != null && (role == null || role in CONTENT_NAMED_ROLES))
}

/**
 * Whether this element *says* it is a control — a link, button or `<summary>`,
 * or an interactive [INTERACTIVE_NAME_FROM_CONTENT_ROLES] role — as opposed to
 * one the capture merely found actionable ([isControl] also counts a bare
 * ref-bearing generic, which may be a fragment of a word: `US` + `$5`).
 */
internal fun Mark.isDeclaredControl(): Boolean =
    name in ACTIONABLE_TAGS || (mayHoldItsName() && explicitRole() in INTERACTIVE_NAME_FROM_CONTENT_ROLES)

private fun Mark.mayHoldItsName(): Boolean =
    name !in HTML_VOID_ELEMENTS && name !in NOT_CONTENT_NAMED_TAGS && !isEditable()

/** Whether this element is a rich-text editor, whose content is its value. */
private fun Mark.isEditable(): Boolean =
    this["contenteditable"]?.trim()?.lowercase()?.let { it != "false" } == true

/**
 * The `alt` given to a nameless graphic inside an unlabelled control, following
 * the `:name:` convention [resolveIcons] uses for a recognised icon with no
 * emoji mapping — a label that reads as "a graphic was here" rather than
 * pretending to name it.
 */
public const val GRAPHIC_PLACEHOLDER_ALT: String = ":svg:"

// Attributes holding an accessible name, in the order they are consulted.
private val NAME_ATTRIBUTES = listOf("aria-label", "title")

/**
 * An element none of whose held events [rendersALabel] — the buffer is only
 * ever handed over here on that condition — with a label inserted where a name
 * or (for a control only) a vanishing graphic gives us something to say: as
 * the element's first child, or, for a control's own name or placeholder, into
 * an empty heading it wraps ([labelPosition]).
 */
private fun withLabel(
    element: NamedElement,
    svgMode: SvgMode,
    refMode: RefMode,
): List<SemanticEvent> {
    val buffer = element.buffer
    val open = element.open
    val isControl = element.kind == CONTROL
    val ownName = open.accessibleName()
    val name = ownName ?: if (isControl) buffer.descendantName() else null
    val label = when {
        name != null -> listOf(Text(name))
        isControl && svgMode == SvgMode.RESOLVE && buffer.holdsAVanishingGraphic() -> listOf(
            Mark("img", isTagged = open.isTagged,
                attributes = mapOf("alt" to GRAPHIC_PLACEHOLDER_ALT)),
            Unmark("img", isTagged = open.isTagged),
        )
        else -> return buffer
    }
    // A rule-2 name is no section title: it stays beside a heading.
    val position = if (isControl && (ownName != null || name == null)) buffer.labelPosition(refMode) else 1
    // A heading left to this control's aria-label that is not the one taking
    // the label is named by its own name after all.
    val insertions = element.deferred
        .map { it.index + 1 to listOf(Text(it.name)) }
        .filter { it.first != position } + (position to label)
    return insertions
        .sortedByDescending { it.first }
        .fold(buffer.toList()) { events, (index, inserted) -> events.inserting(index, inserted) }
}

/**
 * Where a control's label goes in its held events: into the first heading
 * inside it, right after its open mark — a label beside it would leave the
 * heading a bare `#` — unless that one sits in a control or a cell nested in
 * between, whose content it is; else the control's own first child. Never into
 * a cell, which the renderer moves out of the link. A heading *role* counts on
 * a generic container even in running text, where nothing tells it apart any
 * more: simplify unwraps it there, and the label is still the control's
 * content.
 */
private fun List<SemanticEvent>.labelPosition(refMode: RefMode): Int {
    val nestedControls = ArrayDeque<Boolean>() // per open mark inside, whether it is a control or cell
    var openControls = 0
    for (index in 1 until size) {
        when (val event = this[index]) {
            is Mark -> {
                val kind = event.namedKind(refMode, promotesBlockRole = event.isGenericContainer())
                if (openControls == 0 && kind == HEADING) return index + 1
                val isControl = kind == CONTROL || kind == CELL
                if (isControl) openControls++
                nestedControls.addLast(isControl)
            }
            is Unmark -> if (nestedControls.removeLastOrNull() == true) openControls--
            else -> { /* text does not nest */ }
        }
    }
    return 1
}

/**
 * Whether this is the [GRAPHIC_PLACEHOLDER_ALT] image inserted into a nested
 * control: it settles that control and a control around it, but names no
 * heading or cell around it.
 */
private fun SemanticEvent.isGraphicPlaceholder(): Boolean =
    this is Mark && name == "img" && this["alt"] == GRAPHIC_PLACEHOLDER_ALT && "src" !in attributes

/** The first non-blank [NAME_ATTRIBUTES] value on this mark, if any. */
private fun Mark.accessibleName(): String? = NAME_ATTRIBUTES
    .firstNotNullOfOrNull { this[it]?.trim()?.takeIf { name -> name.isNotEmpty() } }

/** The first non-blank accessible name on any descendant of a control (rule 2). */
private fun List<SemanticEvent>.descendantName(): String? = asSequence()
    .drop(1)
    .filterIsInstance<Mark>()
    .firstNotNullOfOrNull { it.accessibleName() }

/**
 * Whether this event, inside a control, heading or cell, reaches the output as
 * that element's label: non-blank text, an `img` with a non-blank `alt`, or an `<svg>` whose
 * `aria-label` [resolveInlineGraphics] will turn into one downstream.
 */
private fun SemanticEvent.rendersALabel(): Boolean = when (this) {
    // Ordinary content, or the text of an `<svg><title>` — that one names its
    // graphic, which resolveInlineGraphics turns into a labelled `img`
    // downstream, so either way a label reaches the output and the element
    // needs nothing from us.
    is Text -> !text.isHtmlBlank()
    is Mark -> when (name) {
        "img" -> !(this["alt"] ?: "").isHtmlBlank()
        // Only what resolveInlineGraphics honours: a `title` attribute names
        // the graphic to nobody once it is dropped, so it is left for rule 2.
        "svg" -> this["aria-label"]?.trim()?.isNotEmpty() == true
        else -> false
    }
    else -> false
}

/**
 * Whether a control's held events hold a graphic that will **vanish** from the output — a
 * nameless `<svg>`, which [resolveInlineGraphics] drops as decorative, or an
 * unnamed `<img>` left without a usable `src` (an inline `data:` icon, a
 * `blob:` or `javascript:` URL), which [resolveLazyImages] drops — asked of
 * the same [LazyImageResolver].
 *
 * Not an unnamed `<img>` with a real `src`: it survives as `![](src)`, which
 * already tells the reader a picture is there, so standing a placeholder beside
 * it (`![:svg:]()![](y18.svg)`, the Hacker News masthead) would say it twice.
 */
private fun List<SemanticEvent>.holdsAVanishingGraphic(): Boolean {
    val images = LazyImageResolver()
    return asSequence()
        .drop(1)
        .any { images.resolve(it) == null || (it is Mark && it.name == "svg") }
}
