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
import com.xemantic.markanywhere.dump.AccessibilityAnnotations
import com.xemantic.markanywhere.html.spec.asciiLowercase
import com.xemantic.markanywhere.html.spec.isHtmlBlank
import com.xemantic.markanywhere.transform.MatcherScope
import com.xemantic.markanywhere.transform.transform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach

/**
 * Simplifies an HTML-derived semantic event stream by keeping only the
 * tags that carry semantic meaning and discarding presentational noise.
 *
 * Each surviving mark carries **how it must render** in its `isTagged` flag,
 * decided here rather than by a name lookup downstream (see [preserve]):
 *
 * - a name the Markdown renderer has syntax for ([MARKDOWN_NATIVE_TAGS]: `p`,
 *   `h1`–`h6`, `ul`, `ol`, `li`, `em`, `strong`, `a`, `img`, the table family,
 *   …) is emitted **untagged**, so it renders as Markdown — `*…*`, `- `, `## `;
 * - every other preserved element (`section`, `nav`, `dialog`, `form`,
 *   `button`, `dl`/`dt`/`dd`, `ruby`, `u`/`cite`, …) is emitted
 *   **tagged**, so it renders as the literal XML wrapper it is — and so is
 *   emphasis Markdown cannot express where it stands (wrapping blocks,
 *   carrying a kept attribute; see [expressEmphasisInMarkdown]).
 *
 * The output is therefore self-describing: a consumer reads `isTagged` instead
 * of replicating the renderer's name map. `renderMarkdown()` keeps a fallback
 * (an untagged mark it has no syntax for still renders as a raw tag), so a
 * hand-built stream that does not set the flag behaves as before.
 *
 * Behaviour by tag class:
 *
 * - **Drop (any element)**: `aria-hidden="true"` — the element is hidden from
 *   the accessibility tree (decorative / duplicate / off-screen), so it and its
 *   whole subtree are discarded, like `display:none`. Checked first, before the
 *   per-tag rules below.
 * - **Drop**: `script`, `style`, `link`, `noscript`, `template`, `canvas` and
 *   `svg` — the wrapper and all of its content are discarded (see
 *   [DROPPED_TAGS]).
 * - **Keep the source, drop the fallbacks**: `iframe`, `video`, `audio`,
 *   `object`, `embed` survive as elements carrying what they embed (see
 *   [EMBEDDED_CONTENT_ATTRS], less a `data:` URI payload under
 *   [SvgMode.RESOLVE]); their children are fallback content for a
 *   renderer we have no equivalent for and are discarded. The one exception
 *   is the **document a same-origin frame embeds**, which a capture nests
 *   inside its `iframe` / `object` as an `html` element: its body is content
 *   of the page (a consent dialog lives there) and is simplified in place,
 *   while its `head` is the frame's metadata, not the page's, and is dropped.
 * - **Unwrap**: `body`, `div`, `span`, `font`, `center`, `tt` — the
 *   wrapper is removed, children flow through unchanged.
 * - **Unwrap (catch-all)**: any element matched by none of the rules — custom
 *   elements / web components, `picture`, `slot`, and whatever HTML gains next.
 *   The wrapper is removed and its whole subtree survives; only [DROPPED_TAGS]
 *   loses its content.
 * - **Wrap**: `menu` keeps its tag (a toolbar of commands is not a bullet list,
 *   and Markdown cannot say so) with a synthetic untagged `ul` nested inside to
 *   carry the items, since an `li` needs a list to take its bullet from.
 * - **Preserve with `id` only**:
 *   - structural: `article`, `aside`, `footer`, `header`, `main`, `nav`,
 *     `section`, `search`, `figure`, `figcaption`, `details`, `summary`,
 *     `address`, `hgroup`
 *   - `dialog` — a closed one is `display:none` per the UA stylesheet and never
 *     reaches this operator, so a surviving dialog is on screen (usually a
 *     modal blocking the rest of the page), which is content-level information
 *   - block content: `p`, `blockquote`, `pre`, `hr`, `br`, `h1`–`h6`,
 *     `ul`, `li`, `dl`, `dt`, `dd`, table family (`table`, `thead`,
 *     `tbody`, `tfoot`, `tr`, `caption`)
 * - **Preserve, drop all attributes**: inline emphasis — `em`, `strong`,
 *   `del`, `mark`, `sub`, `sup`, `u`, `small`, `cite`, `abbr`, `kbd`,
 *   `samp`, `var`, `time`, `q`, `dfn`, `ins` — and the ruby
 *   annotation group ([RUBY_TAGS]), whose annotation is parallel to its base
 *   text and so cannot be flattened into it
 * - **Rename to Markdown emphasis**: `b` → `strong`, `i` → `em`, `s` and
 *   `strike` → `del` — unless Markdown cannot express the element there (see
 *   [expressEmphasisInMarkdown])
 * - **Preserve with attribute whitelist**:
 *   - `a` — `href`, `title`, `id`; an `a` with no `href` at all is a
 *     placeholder, not a link (HTML §4.5.1), and is unwrapped unless the
 *     capture found it actionable (it carries a kept ref, and stays a link for
 *     [encodeActionableRefs] to fold the ref into) or a caller keep-attribute
 *     promotes it (kept as a tag, not a Markdown link) — or, with
 *     `keepFragmentTargets`, it is a named-anchor target (kept as a tag with
 *     its `id`, `name` and `title`). An empty `href=""` names the current
 *     document and stays a link.
 *   - `img` — `src`, `alt`, `title`, `id`
 *   - `code` — `class` (language hint), `id`
 *   - `ol` — `start`, `id`
 *   - `th`, `td` — `align`, `colspan`, `rowspan`, `scope`, `headers`, `id`
 *   - form elements — their semantically meaningful attributes
 * - **ARIA role promotion**: a `role` attribute on an otherwise generic element
 *   recovers the semantics the author expressed through it — `role="heading"`
 *   (+ `aria-level`) → `h1`–`h6`, `role="img"` → `img` (accessible name —
 *   `aria-label`, else `title` — as `alt`), `role="separator"` → `hr`, `role="presentation"`/`"none"` → unwrap,
 *   `role="dialog"`/`"alertdialog"` → `dialog` when `aria-modal="true"`, else a
 *   `section` keeping the `role`, and the landmark / list / table-grid roles
 *   (see [ROLE_TO_TAG]) → their semantic tag. The role is the first token of
 *   the `role` token list a browser recognises ([explicitRole]). Promotion is gated to generic
 *   containers ([isGenericContainer]: the [UNWRAPPED_TAGS] and custom
 *   elements) so a `role` only upgrades an element that would otherwise be
 *   unwrapped and never overrides a native semantic tag (a `<form
 *   role="search">` stays a form). The `presentation`/`none` unwrap is the
 *   exception — it deliberately strips an element's own semantics, so it
 *   applies to any element. The now-redundant `role` is dropped — except
 *   where it still tells more than the tag (an alert dialog, a non-modal
 *   dialog kept as a `section`). A role promoting to a block is promoted only
 *   where Markdown can hold a block — not in running text (a paragraph, a
 *   heading, inline code, a cell; inline formatting does not count, as a raw
 *   `<b>` wrapping a block is opened as one) and, for a role holding text,
 *   not on an element captured as an inline-level box (see
 *   [BlockRoleContext]) — and a separator the capture found actionable is a
 *   splitter widget ([isSplitter]), never a `---`.
 * - **ARIA keep-set (every preserved element)**: on top of each element's own
 *   whitelist, the accessible name and actionable state survive — `aria-label`,
 *   `aria-expanded`, `aria-haspopup`, `aria-current`, `aria-checked`,
 *   `aria-selected`, `aria-pressed`, `aria-disabled`, `aria-modal` (see
 *   [ARIA_KEEP]). These
 *   are often the only label on an icon control and the state an LLM-driven
 *   agent needs to decide how to interact. Inline emphasis carries no
 *   attributes, so it does not surface these. Other `aria-*` (id-reference,
 *   live-region, positional) and `role` are dropped, with one exception: a
 *   generic `div`/`span` or custom element kept for its actionable ref (a
 *   control the page built out of one — a checkbox, a star toggle, a
 *   `<sl-tab>`) keeps its `role`, the only thing saying what kind of control
 *   it is, and its value (`aria-valuenow` and the like) when it is a range.
 * - **Caller keep-set ([keepAttributes])**: a generic escape hatch for
 *   application-specific attributes the caller wants to survive simplification
 *   — e.g. a `golemId` correlation id mapping events back to their source DOM
 *   nodes. These are kept on every preserved element (on top of its own
 *   whitelist and the ARIA keep-set), are carried through inline emphasis
 *   (which otherwise drops all attributes), and **promote an otherwise-unwrapped
 *   element to a preserved wrapper** when it actually carries one (so a
 *   `<span golemId="…">` survives instead of being unwrapped; a `<span>`
 *   without survives as an unwrap). They never resurrect a dropped subtree
 *   (`script` / `style` / `aria-hidden`). Empty by default, so the default
 *   behaviour is unchanged. Note: at Markdown render time, attributes on
 *   emphasis / `img` / void elements are dropped (Markdown syntax can't carry
 *   them) — the keep-attribute still survives in the event stream and in
 *   `asHtml()` output.
 *
 * Metadata extraction: `<html lang>` and any `<meta name="…"
 * content="…">` inside `<head>`, along with `<title>` text, are collected
 * and emitted as a single synthetic `frontmatter` mark holding one `entry`
 * (`key` attribute, value as text) per item — the parser's structured front
 * matter vocabulary — just before `<body>` content streams through. Technical meta
 * names that carry no content signal (rendering hints such as `viewport` and
 * `theme-color`, crawler / verification directives such as `robots` and
 * `*-verification`, platform tile metadata such as `msapplication-*` and
 * `apple-*`) are dropped so they don't inflate the frontmatter, and so are a
 * value with nothing visible in it (whitespace, NBSP included, or invisible
 * format chars such as a zero-width space — `<html lang>` too) and
 * application state that single-page apps ship in `<meta>` — structured JSON
 * (raw, percent-encoded or serialised into a JSON string) and opaque blobs
 * over 4096 chars that do not read as text. Meta names are
 * ASCII case-insensitive, so of several names differing only in letter case
 * the first one (spelling and value) wins, as HTML resolves duplicate
 * `<meta>` elements — unlike [wrapInHtmlDocument], which resolves duplicate
 * front matter keys as YAML readers do; a
 * `lang` meta is spelled `lang` and yields to `<html lang>`, the document's
 * actual language. Those discarded values and merged
 * names are what does not survive a [wrapInHtmlDocument] round-trip. When
 * `<head>` holds several `<title>`s, the first non-blank one wins, over a
 * `<meta name="title">` (in any letter case) too, with its whitespace
 * stripped and collapsed as `document.title` does and any non-breaking space
 * at its edges trimmed. If `<head>` is absent or
 * yields no metadata, no frontmatter mark is emitted.
 *
 * Matcher registration is grouped: per-tag explicit matchers come first
 * (so they win the `firstOrNull` race), then a small number of
 * expression-based matchers handle whole tag families via set / map
 * lookup — one matcher per family, not one per tag. A `match("*")` unwrap
 * closes the list, so an element no earlier rule claims keeps its content
 * instead of taking it down with it.
 *
 * A plain stream operator, so it composes with the rest of the HTML pipeline
 * by chaining — e.g. `flow.applyAccessibility().simplifyHtml()`. The rule
 * block is rebuilt on **every collection**, which reinitialises the
 * `metadata` / `titleText` state captured below on each run, so the
 * same flow can be collected repeatedly without state leaking between
 * collections.
 *
 * @param keepAttributes application-specific attribute names to preserve on
 *   every element that survives simplification (see the "Caller keep-set"
 *   behaviour above). Empty by default.
 * @param svgMode what to do with an inline `<svg>`. [SvgMode.RESOLVE] (the
 *   default) drops the subtree, having let `resolveInlineGraphics` lift any
 *   accessible name out of it first; [SvgMode.PRESERVE] keeps it tagged with
 *   its own attributes intact, for a consumer that renders graphics rather
 *   than reading them — minus a `script`, an `aria-hidden` part, and the
 *   capture's annotations, which obey the same rules as everywhere else.
 *   It also decides a `data:` URI payload in the `src` / `poster` / `data`
 *   of embedded content: dropped under [SvgMode.RESOLVE], kept under
 *   [SvgMode.PRESERVE].
 * @param keepFragmentTargets whether an `<a>` without `href` that is a
 *   named-anchor target keeps its `id` / `name` (and `title`) as a tagged `a`
 *   instead of being unwrapped like any other placeholder — so a `#sec2` link
 *   in the output still finds `<a id="sec2">` (issue #138). **Meant for HTML
 *   output only** (`simplifyHtml(keepFragmentTargets = true).renderHtml()`),
 *   hence off by default and never set by [transformHtmlToMarkdown]: a
 *   Markdown link carries no attributes, and the Markdown renderer emits a
 *   raw `<a>` that starts a line as a block-level tag, so an anchor at the
 *   start of a list item, a paragraph or a code line splits it apart (inside
 *   a fence it even becomes literal text). A target is an anchor with a
 *   non-blank `id` or `name` (fragment navigation resolves a `#name` against
 *   an element's `id` and, for an `<a>` alone, its `name`) that is no script
 *   hook — one the capture found actionable (other than by a negative
 *   `tabindex` alone), or carrying an ARIA role, a
 *   `tabindex` that puts it in the tab order or an event handler attribute,
 *   is a scripted control whose `id` is a hook for code, not a place to link
 *   to, so it is unwrapped even here (a skip-link target's `tabindex="-1"`
 *   does not count). An `<a>` kept for another reason (a hyperlink, a kept
 *   ref or keep-attribute) keeps its `name` too. Heuristic, not proof:
 *   whether any link actually points at the anchor is only known once the
 *   whole document has been read. **Scope**: only `<a>` elements are
 *   rescued — an `id` on an element that is unwrapped anyway (a footnote
 *   `<span id="fn1">`, a section `<div id="intro">`) is still dropped with
 *   its tag, here as without the flag.
 */
public fun Flow<SemanticEvent>.simplifyHtml(
    keepAttributes: Set<String> = emptySet(),
    svgMode: SvgMode = SvgMode.RESOLVE,
    keepFragmentTargets: Boolean = false,
): Flow<SemanticEvent> = simplifyHtmlElements(keepAttributes, svgMode, keepFragmentTargets)
    .expressEmphasisInMarkdown()

private fun Flow<SemanticEvent>.simplifyHtmlElements(
    keepAttributes: Set<String>,
    svgMode: SvgMode,
    keepFragmentTargets: Boolean,
): Flow<SemanticEvent> = flow {
    // Each element's display, read ahead of the rules — which would see the
    // element showing an unmarked stream is a capture only if no earlier rule
    // claimed it — and so current for the element a rule is matching.
    val displays = CapturedDisplayReader()
    // Likewise whether the element sits where a block role may promote it.
    val blockContext = BlockRoleContext()
    emitAll(
        onEach {
            when (it) {
                is Mark -> blockContext.open(it, displays.open(it))
                is Unmark -> {
                    displays.close()
                    blockContext.close()
                }
                is Text -> { /* no element */ }
            }
        }.simplifyHtmlRules(keepAttributes, svgMode, keepFragmentTargets, displays, blockContext)
    )
}

private fun Flow<SemanticEvent>.simplifyHtmlRules(
    keepAttributes: Set<String>,
    svgMode: SvgMode,
    keepFragmentTargets: Boolean,
    displays: CapturedDisplayReader,
    blockContext: BlockRoleContext,
): Flow<SemanticEvent> = transform {

    // A value that tells a reader nothing is never added — judged by
    // `isMetadataValue`, not HTML whitespace: rendered, an NBSP-only or
    // zero-width value is as empty as a blank one. `ensureFrontmatterTitle`
    // judges a title the same way, so a title kept here is never replaced
    // there.
    val metadata = HeadMetadata()
    val titleText = StringBuilder()
    // The first non-blank `<title>` wins, over a `<meta name="title">` too —
    // unlike `document.title`, which takes the first `<title>` even when
    // blank, since a blank title tells the reader nothing. Overwriting a meta
    // title keeps the entry where the first candidate appeared.
    var titleFromElement = false

    // Attribute map kept on a preserved element: its own [names] whitelist, the
    // ARIA name/state keep-set, and any caller-requested [keepAttributes]. An
    // explicit `class` in [names] (e.g. `code`'s language hint) keeps the full
    // attribute value.
    fun preserveAttrs(
        event: SemanticEvent.Mark,
        vararg names: String,
    ): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (name in names) event[name]?.let { result[name] = it }
        for (name in ARIA_KEEP) event[name]?.let { result[name] = it }
        for (name in keepAttributes) event[name]?.let { result[name] = it }
        return result
    }

    // Just the caller-requested keep-attributes present on this event (no ARIA,
    // no per-tag whitelist) — used to carry the correlation attribute through
    // elements that otherwise drop all attributes (inline emphasis) or are
    // unwrapped. Empty when the caller requested none, so the emitted mark is
    // identical to the no-attributes form and default behaviour is unchanged.
    fun extraKept(event: SemanticEvent.Mark): Map<String, String> {
        if (keepAttributes.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (name in keepAttributes) event[name]?.let { result[name] = it }
        return result
    }

    // Whether the keep-attributes of an element that would be unwrapped
    // promote it to a preserved wrapper, so an attribute the caller asked for
    // (e.g. a `golemId` correlation id) is not lost with the tag. A
    // contentless annotation alone never does (see [CONTENTLESS_ANNOTATIONS]):
    // it is no longer needed once the element is gone.
    fun promotes(kept: Map<String, String>): Boolean = kept.carriesContentAttribute()

    // --- aria-hidden subtree drop (must win over every other matcher) ---

    // `aria-hidden="true"` removes the element from the accessibility tree
    // (decorative, duplicated, or off-screen content) — drop it and its whole
    // subtree, like `display:none`. Registered first so it beats the per-tag
    // and group matchers below in the `firstOrNull` race; the empty body skips
    // the subtree (no `children()` call).
    match({ this["aria-hidden"]?.equals("true", ignoreCase = true) == true }) { /* drop */ }

    // --- vector graphics passthrough (before the DROPPED_TAGS group) ----

    // In PRESERVE the whole `<svg>` subtree is kept tagged, for a consumer
    // rendering the graphics rather than reading them as text.
    //
    // A rule is not enough on its own: the catch-all would *unwrap* every
    // `<path>` / `<defs>` / `<linearGradient>` below it and spill the vector
    // data as text, so the subtree descends in its own mode whose wildcard
    // keeps each element instead. The element's own attributes pass through —
    // `viewBox` and `d` are the content here, not presentational noise — but
    // the capture's annotations do not, unless the caller asked for one (the
    // pipeline asks for the ref it will encode): a mode-scoped wildcard
    // shadows every default-mode rule, so the ref / annotation contract, the
    // `aria-hidden` drop and the `script` drop are repeated here.
    //
    // Not `passthrough(mode = "svg")` for two reasons: it keeps attributes
    // verbatim, and it keeps each mark's `isTagged` — while the SVG names that
    // collide with Markdown-native ones (`a`, `title`) must render as literal
    // tags, so an untagged hand-built svg is re-tagged on purpose.
    if (svgMode == SvgMode.PRESERVE) {
        fun svgAttributes(event: SemanticEvent.Mark): Map<String, String> =
            event.attributes.filterKeys { it !in CAPTURE_ANNOTATIONS || it in keepAttributes }
        suspend fun MatcherScope.keepSvgElement(event: SemanticEvent.Mark) {
            tag(event.name, svgAttributes(event)) { children(mode = "svg") }
        }
        match("svg") { event -> keepSvgElement(event) }
        match({ this["aria-hidden"]?.equals("true", ignoreCase = true) == true }, mode = "svg") { /* drop */ }
        match("script", mode = "svg") { /* drop */ }
        match("*", mode = "svg") { event -> keepSvgElement(event) }
        matchText(mode = "svg") { +it }
    }

    // --- metadata extraction (explicit per-tag) -------------------------

    match("html") { event ->
        event["lang"]?.let { metadata.addFromHtml("lang", it.normalizeLang()) }
        children()
    }

    match("head") {
        // Descend in "head" mode so title/meta resolve and loose text is
        // swallowed (see the mode-scoped matchText below); emit no mark.
        children(mode = "head")
        afterClose {
            if (metadata.isNotEmpty()) {
                "frontmatter" {
                    for ((key, value) in metadata.values) {
                        "entry"("key" to key) { +value }
                    }
                }
            }
        }
    }

    match("title") {
        // Capture the title's text as a candidate; the mark itself is dropped.
        // A page can carry several <title>s (e.g. after a client-side
        // navigation), so each is collected on its own.
        titleText.clear()
        children(mode = "titleText")
        afterClose {
            // as `document.title` reads it, edges trimmed (normalizeTitle)
            val title = titleText.toString().normalizeTitle()
            if (!titleFromElement && isMetadataValue(title)) {
                metadata["title"] = title
                titleFromElement = true
            }
        }
    }

    match("meta") { event ->
        val name = event["name"]
        val content = event["content"]
        // cheapest checks first, so the JSON parse runs only for a meta
        // that would otherwise be added
        if (name != null && content != null && metadata.acceptsFromHtml(name, content)) {
            val normalizedName = name.asciiLowercase()
            if (!isNoiseMetaName(normalizedName) && !isApplicationStateMeta(content)) {
                val value = when (normalizedName) {
                    // as a <title> element's text reads
                    "title" -> content.normalizeTitle()
                    // as <html lang> is read above
                    "lang" -> content.normalizeLang()
                    else -> content
                }
                // the keys wrapInHtmlDocument turns back into <title> and
                // <html lang> are spelled as it reads them
                metadata.addFromHtml(if (normalizedName in HEAD_KEYS) normalizedName else name, value)
            }
        }
    }

    // Loose text directly inside <head> is structural noise — swallow it.
    matchText(mode = "head") { /* discard */ }

    // An unrecognised head child (say an `<x-config>` payload) is still head
    // content: unwrap it *in head mode*, so a tag nested inside it — a `<p>`,
    // in a hand-built or `parse()`-sourced stream (Chrome's parser relocates
    // unknown elements out of `<head>`) — meets these head rules and not the
    // body ones, which would emit it as content. The default catch-all at the
    // bottom would reset the mode. An expression, not `match("*", mode =
    // "head")`: a mode-scoped wildcard shadows every default-mode rule, and
    // the `title` / `meta` rules above must keep resolving in here.
    match({ name !in HEAD_METADATA_TAGS }, mode = "head") { children(mode = "head") }

    // <title> text (including text inside nested inline marks) is captured
    // into metadata rather than emitted; the wildcard unwraps any nested
    // mark while keeping its text flowing to the capture above.
    matchText(mode = "titleText") { titleText.append(it) }
    match("*", mode = "titleText") { children(mode = "titleText") }

    // --- tags with custom attribute whitelists (explicit per-tag) -------

    // An `<a>`'s `name` is a fragment target like its `id` (see
    // `keepFragmentTargets`), but kept only on request, whichever rule keeps
    // the anchor: by default the Markdown renderer would carry it along on
    // every raw `<a>` it emits (a block-wrapping link, a promoted placeholder).
    val anchorName = if (keepFragmentTargets) arrayOf("name") else emptyArray()

    match("a") { event ->
        val kept = extraKept(event)
        when {
            event.isHyperlink() ->
                preserve("a", preserveAttrs(event, "href", "title", "id", *anchorName)) { children() }
            // A placeholder `<a>` (no `href`) the capture found actionable — a
            // scripted control: it stays a link, so the ref is folded into its
            // destination (`[more](ref:5:)`) and the reader can still act on it.
            AccessibilityAnnotations.REF in kept ->
                preserve("a", preserveAttrs(event, "title", "id", *anchorName)) { children() }
            // Kept for a caller's attribute, like an unwrapped `<span>` is — as a
            // tag, since a Markdown link would claim a destination there is none.
            promotes(kept) -> tag("a", preserveAttrs(event, "title", "id", *anchorName)) { children() }
            // A named-anchor target, kept only on the HTML consumer's request
            // (see `keepFragmentTargets`) — as a tag, for the same reason.
            keepFragmentTargets && event.isFragmentTarget() ->
                tag("a", preserveAttrs(event, "title", "id", "name")) { children() }
            // Otherwise it is no link at all (tag lists, scripting hooks): only
            // its content survives.
            else -> children()
        }
    }

    match("img") { event ->
        preserve("img", preserveAttrs(event, "src", "alt", "title", "id")) { /* void */ }
    }

    match("code") { event ->
        preserve("code", preserveAttrs(event, "class", "id")) { children() }
    }

    match("ol") { event ->
        preserve("ol", preserveAttrs(event, "start", "id")) { children() }
    }

    // `<menu>` is a toolbar of commands, not a bullet list — a distinction
    // Markdown cannot express, so the tag is kept (it has no Markdown syntax,
    // hence `preserve` tags it) and a `ul` is nested inside to carry the items.
    // The nested list is what makes them render as `- ` items: `li` is a
    // Markdown-native mark and the renderer takes an item's bullet from the
    // enclosing list frame, which only `ul`/`ol` opens. Renaming `menu` to `ul`
    // would render identically but throw the semantics away; emitting the bare
    // `li`s instead would fall back on the renderer's orphan-item recovery,
    // which yields a loose list. The whole child run is wrapped — a `<menu>`
    // whose content model is anything but `li` is malformed HTML anyway.
    match("menu") { event ->
        preserve("menu", preserveAttrs(event, "id")) {
            preserve("ul") { children() }
        }
    }

    match("th") { event ->
        preserve("th", preserveAttrs(event, "align", "colspan", "rowspan", "scope", "headers", "id")) {
            children()
        }
    }

    match("td") { event ->
        preserve("td", preserveAttrs(event, "align", "colspan", "rowspan", "scope", "headers", "id")) {
            children()
        }
    }

    // --- ARIA role promotion (explicit, before the tag-family groups) ---

    // Recover the document semantics an author expressed via `role` on otherwise
    // generic containers (the div/span soup of SPAs and design systems, and the
    // web components replacing it). The promotion matchers are gated to
    // isGenericContainer so a `role` never overrides a native semantic tag — a
    // `<form role="search">` stays a form, a `<button role="button">` stays a
    // button — it only upgrades an element that would otherwise be unwrapped.
    // The now-redundant `role` is dropped (it is not in ARIA_KEEP).
    // `presentation`/`none` is the exception: it strips an element's *own*
    // semantics on purpose, so it applies to any element (e.g. a layout
    // `<table role="presentation">`), promoted by a caller keep-attribute like
    // the generic-container rule is — unless ARIA's conflict resolution keeps
    // the element's implicit role (focusable, or a global ARIA attribute), the
    // same verdict `applyAccessibility` reaches (which, in the pipeline, has
    // already resolved every such role before this rule sees the element).
    match({ name !in DROPPED_TAGS && hasPresentationalRole() }) { event ->
        val kept = extraKept(event)
        if (promotes(kept)) preserve(event.name, kept) { children() }
        else children()
    }

    // `role="heading"` + `aria-level` → `h1`–`h6` (see [ariaHeadingLevel]).
    match({ isGenericContainer() && explicitRole() == "heading" && blockContext.promotes }) { event ->
        preserve("h${event.ariaHeadingLevel()}", preserveAttrs(event, "id")) { children() }
    }

    // `role="img"` → image; its accessible name becomes the alt text.
    match({ isImageRole() }) { event ->
        val attrs = preserveAttrs(event, "id").toMutableMap()
        // accname: `aria-label` (step 2C), else the tooltip `title` (step 2I)
        (event["aria-label"] ?: event["title"])?.let { attrs["alt"] = it }
        preserve("img", attrs) { /* void — descriptive children collapse to the name */ }
    }

    // `role="dialog"` / `"alertdialog"` → `<dialog>`, but only for one claiming
    // to block the page (`aria-modal="true"`): a native dialog survives only
    // when shown (closed it is `display: none`), while a `<div>` keeps its role
    // on a drawer or popover hidden by a transform or `opacity: 0`, which the
    // capture sees as laid out. Without the claim it is a labelled region. The
    // `role` survives wherever it tells more than the tag: an alert dialog, or
    // a dialog that is a `<section>`.
    //
    // In running text, where no block can go, a modal one is still marked —
    // by an empty `span` carrying the role and `aria-modal` before its
    // content, since a blocking modal is the first thing an agent must act on
    // and a raw `span` cannot wrap the button it nearly always holds. A
    // non-modal one there (usually a hidden drawer) is unwrapped.
    match({
        isGenericContainer() && explicitRole() in DIALOG_ROLES &&
                (blockContext.promotes || isModal())
    }) { event ->
        val role = event.explicitRole()!!
        if (!blockContext.promotes) {
            preserve("span", mapOf("role" to role) + preserveAttrs(event, "id")) { /* a marker */ }
            children()
        } else if (event.isModal()) {
            val attrs = if (role == "alertdialog") {
                mapOf("role" to role) + preserveAttrs(event, "id")
            } else preserveAttrs(event, "id")
            preserve("dialog", DIALOG_SHOWN + attrs) { children() }
        } else {
            preserve("section", mapOf("role" to role) + preserveAttrs(event, "id")) { children() }
        }
    }

    // A native `<dialog>` is kept, not flattened into a stray paragraph: one
    // on screen is usually a modal blocking the rest of the page — for an
    // agent, the first thing to act on. It says whether it is shown, since a
    // browser rendering the output hides a `<dialog>` without `open`: the
    // source's own `open`, or a layout capture, as a closed dialog is
    // `display: none` per the UA stylesheet and `applyAccessibility` has
    // already dropped it — the dialog's own display is no evidence, a dump
    // captured before every display was recorded left a CSS-shown dialog's
    // `block` out. A hand-built or parsed stream, or the in-page walker's,
    // drops no closed dialog, so a dialog there is shown only if its markup
    // says so.
    match("dialog") { event ->
        val shown = event["open"] != null ||
                (displays.isLayoutCapture && displays.current != CapturedDisplay.Known("none"))
        val attrs = preserveAttrs(event, "id")
        preserve("dialog", if (shown) DIALOG_SHOWN + attrs else attrs) { children() }
    }

    // `role="separator"` → thematic break (void). A focusable one — the
    // capture found it actionable ([isSplitter]) — is a splitter widget
    // instead (ARIA): it stays the generic element it is, kept as a control
    // carrying its ref, name and value when the ref is kept, which a `---`
    // cannot, and unwrapped when it is not.
    match({
        isGenericContainer() && explicitRole() == "separator" && blockContext.promotes && !isSplitter()
    }) { event ->
        preserve("hr", preserveAttrs(event, "id")) { /* void */ }
    }

    // Remaining promotable roles are straight renames to the semantic tag,
    // keeping `id` (+ ARIA name/state via preserveAttrs); children flow through.
    match({
        isGenericContainer() && explicitRole() in ROLE_TO_TAG &&
                (explicitRole() in INLINE_ROLES || blockContext.promotes)
    }) { event ->
        val target = ROLE_TO_TAG.getValue(event.explicitRole()!!)
        preserve(target, preserveAttrs(event, "id")) { children() }
    }

    // --- group rules (one matcher per family, name lookup) --------------

    // Not descending (no children()) skips the wrapper and its whole subtree.
    match({ name in DROPPED_TAGS }) { }

    // Unwrap presentational wrappers and custom elements — unless their
    // keep-attributes promote them (see `promotes`).
    match({ isGenericContainer() }) { event ->
        val kept = extraKept(event)
        if (!promotes(kept)) children()
        // A generic element kept for its ref is a control the page built out
        // of a `<div>` or a web component — Gmail's checkboxes, star toggles
        // and toolbar buttons, a Shoelace `<sl-tab>` — carry nothing but
        // `role` and `aria-label`, so without them the agent reads an empty
        // `<div ref="…">` it cannot tell from any other.
        else if (AccessibilityAnnotations.REF in kept) {
            preserve(event.name, preserveAttrs(event, "role", *ARIA_VALUE)) { children() }
        }
        else preserve(event.name, kept) { children() }
    }

    match({ name in PRESERVE_WITH_ID_TAGS }) { event ->
        preserve(event.name, preserveAttrs(event, "id")) { children() }
    }

    // `b` / `i` / `s` / `strike` leave here tagged; expressEmphasisInMarkdown
    // renames them to Markdown emphasis wherever Markdown can express it.
    match({ name in INLINE_FORMATTING_TAGS }) { event ->
        preserve(event.name, extraKept(event)) { children() }
    }

    // Ruby annotations are preserved as inline raw HTML rather than unwrapped:
    // the annotation is *parallel* to its base text, not sequential, so
    // flattening glues the two together (`漢字` + `kanji` → `漢字kanji`) and no
    // separator can repair it. Keeping the group intact is also the only option
    // that does not decide on the consumer's behalf whether pronunciation is
    // content. Markdown carries them as inline HTML and the parser recognises
    // all three as inline elements, so they round-trip.
    match({ name in RUBY_TAGS }) { event ->
        preserve(event.name, extraKept(event)) { children() }
    }

    // Embedded content: keep the element and the resource it points at, drop
    // the fallbacks. Its markup children are *fallback* content for a renderer
    // we have no equivalent for (HTML §4.8) — but the element itself names
    // something a reader may want to follow: a video to fetch, an embedded
    // PDF, or the cross-origin frame a consent dialog lives in.
    // `applyAccessibility` has already removed the hidden analytics and SSO
    // frames upstream, so what reaches here is what a person would actually
    // see on the page.
    //
    // A frame is different: a capture nests the document a *same-origin*
    // frame embeds inside its element (the way a screen reader reads it — a
    // captured stream carries no fallback markup at all), and that document's
    // body is page content. So `iframe` / `frame` / `object` descend in
    // "frame" mode,
    // where the frame's `html` unwraps, its `head` (the frame's title and
    // metadata, not the page's) is dropped, its `body` returns to the default
    // rules, and anything else — fallback markup, in a hand-built stream — is
    // discarded as before.
    match({ name in EMBEDDED_CONTENT_ATTRS }) { event ->
        val allowed = EMBEDDED_CONTENT_ATTRS.getValue(event.name)
        val attributes = preserveAttrs(event, *allowed).let { attributes ->
            // A `data:` poster, object or frame source is kilobytes of base64
            // a model cannot use — dropped as resolveLazyImages drops a
            // `data:` image, and kept for a reader under SvgMode.PRESERVE.
            if (svgMode == SvgMode.PRESERVE) attributes
            else attributes.filter { (name, value) -> name !in EMBEDDED_URL_ATTRS || !value.isDataUrl() }
        }
        preserve(event.name, attributes) {
            if (event.name in FRAME_TAGS) children(mode = "frame")
        }
    }
    match("html", mode = "frame") { children(mode = "frame") }
    match("head", mode = "frame") { /* the frame's metadata, not the page's */ }
    match("body", mode = "frame") { children() }
    match("*", mode = "frame") { /* fallback markup */ }
    matchText(mode = "frame") { /* structural whitespace or fallback text */ }

    match({ name in FORM_ELEMENT_ATTRS }) { event ->
        val allowed = FORM_ELEMENT_ATTRS.getValue(event.name)
        // a secret the capture left out still says whether it is filled
        val redacted = event[AccessibilityAnnotations.REDACTED]
            ?.let { mapOf(REDACTED_ATTRIBUTE to it) }.orEmpty()
        preserve(event.name, preserveAttrs(event, *allowed) + redacted) { children() }
    }

    match("icon") {
        children()
    }

    // --- catch-all (registered last, so every rule above wins) ----------

    // An element in none of the sets above is *unwrapped*, not dropped: the
    // transform framework skips the whole subtree of a mark that has no
    // matcher, so without this rule an unrecognised element would swallow its
    // text, headings, images and controls along with itself. The open set of
    // custom elements / web components (`acf-button-standard`, `g-snackbar`,
    // `svelte-css-wrapper`, …) can't be enumerated by an allowlist, and those
    // wrappers — frequently `display: contents` — are exactly what unwrapping
    // is for. Elements whose content genuinely carries no meaning must be
    // listed in [DROPPED_TAGS] instead.
    match("*") { children() }

    // Body content text passes through unchanged.
    matchText { +it }
}

/**
 * Emits a preserved element, letting the mark itself carry how it must render.
 *
 * A name the Markdown renderer has syntax for stays **untagged**, so it renders
 * as Markdown (`em` → `*…*`, `ul` → `- `, `h2` → `## `); every other name is
 * **tagged**, so it renders as the literal XML wrapper it is. Deciding here —
 * where the HTML knowledge lives — is what makes the output stream
 * self-describing: a consumer reads `isTagged` instead of replicating the
 * renderer's name map, and the two can no longer drift apart silently.
 *
 * Every preserved element goes through this helper, so no call site can forget
 * the decision.
 */
private suspend fun MatcherScope.preserve(
    name: String,
    attributes: Map<String, String> = emptyMap(),
    block: suspend MatcherScope.() -> Unit,
) {
    if (name in MARKDOWN_NATIVE_TAGS) name(attributes, block)
    else tag(name, attributes, block)
}

/**
 * Mark names the Markdown renderer has native syntax for, so [simplifyHtml]
 * leaves them untagged.
 *
 * This MUST mirror `MARKDOWN_NATIVE_MARK_NAMES` in markanywhere-render's
 * `MarkdownRendering.kt` — the two modules are siblings with no shared home for
 * the set, the same arrangement as [LINK_BLOCK_CONTENT_TAGS]. `SimplifyHtmlTest`
 * asserts the two are equal, so a drift fails CI instead of silently emitting a
 * `<ul>` tag where a `- ` list was meant.
 */
internal val MARKDOWN_NATIVE_TAGS: Set<String> = setOf(
    "frontmatter",
    "h1", "h2", "h3", "h4", "h5", "h6",
    "p", "blockquote", "hr", "br",
    "ul", "ol", "li",
    "pre", "code",
    "strong", "em", "del", "mark", "sup",
    "a", "img",
    "table", "thead", "tbody", "tr", "th", "td", "caption",
)

// Elements dropped together with their whole subtree. Everything not listed
// here is either matched by a rule above or unwrapped by the catch-all, so
// this set is what keeps the catch-all from spilling noise into the output.
private val DROPPED_TAGS = setOf(
    // no rendered content
    "script", "style", "link", "noscript",
    // inert content, only instantiated by script
    "template",
    // Pixels drawn by script: unlike the other embedded content there is no
    // source to point a reader at, and the fallback children are boilerplate
    // far more often than the accessible representation the spec intends.
    "canvas",
    // Vector graphics. Dropping the root is enough — the whole `<path>` /
    // `<defs>` / `<symbol>` family below it is skipped with it, so the SVG
    // element names (several of which collide with HTML ones: `title`, `a`,
    // `image`) need no listing. An `<svg>` carrying an accessible name is
    // already turned into an `<img>` by `resolveInlineGraphics`, upstream of
    // this operator in `transformHtmlToMarkdown`.
    "svg",
)

// The ruby annotation group (HTML §4.5.10-12): base text plus its annotation
// (`rt`) and the parenthesis fallback (`rp`). Preserved as inline raw HTML —
// see the matcher for why flattening is not an option.
private val RUBY_TAGS = setOf("ruby", "rt", "rp")

// ARIA roles promoted to the equivalent semantic tag (straight rename, children
// preserved). `heading`, `img`, `separator`, and `presentation`/`none` are
// handled separately because they need a level, alt text, void output, or an
// unwrap respectively. Landmarks, list/grouping, and the ARIA table/grid family
// are covered here so authored-on-`<div>` structure survives into Markdown.
private val ROLE_TO_TAG = mapOf(
    // landmarks
    "article" to "article",
    "banner" to "header",
    "complementary" to "aside",
    "contentinfo" to "footer",
    "main" to "main",
    "navigation" to "nav",
    "region" to "section",
    "search" to "search",
    // grouping / block content
    "list" to "ul",
    // deprecated in ARIA 1.2 as a synonym of `list`
    "directory" to "ul",
    "listitem" to "li",
    "paragraph" to "p",
    "blockquote" to "blockquote",
    "code" to "code",
    "figure" to "figure",
    // table / grid family
    "table" to "table",
    "grid" to "table",
    "rowgroup" to "tbody",
    "row" to "tr",
    "columnheader" to "th",
    "rowheader" to "th",
    "cell" to "td",
    "gridcell" to "td",
)

// Roles a generic container promotes to a `<dialog>` (modal) or a `<section>`.
private val DIALOG_ROLES = setOf("dialog", "alertdialog")

// Whether this dialog claims to block the page.
private fun SemanticEvent.Mark.isModal(): Boolean = this["aria-modal"]?.lowercase() == "true"

// Roles a generic container promotes to Markdown inline content, which may sit
// anywhere text does.
private val INLINE_ROLES = setOf("img", "code")

// Roles a generic container promotes to a block (see [BlockRoleContext]).
private val BLOCK_ROLES =
    ROLE_TO_TAG.keys + DIALOG_ROLES + setOf("heading", "separator") - INLINE_ROLES

// Promoted roles whose own content is running text: a block role inside one
// is not promoted either. A cell counts, as a GFM cell holds one line.
private val RUNNING_TEXT_ROLES = setOf(
    "heading", "paragraph", "code", "cell", "gridcell", "columnheader", "rowheader",
)

// Block roles holding running text rather than other blocks — the only ones
// an inline-level box keeps on a line of text. A container role on an inline
// box is block-in-inline layout (an unstyled custom element computes `inline`
// whatever it holds), and one on `inline-flex` / `inline-grid` /
// `inline-table` lays out its items as blocks, so it is promoted either way.
private val LEAF_BLOCK_ROLES = setOf("heading", "paragraph", "separator")

// Elements whose content is running text that Markdown cannot break with a
// block: a paragraph, a heading, preformatted or inline code, a table cell (a
// GFM cell holds one line). Not inline formatting: a raw `<b>` wrapping a
// block is opened as a block, so a block role inside one is promoted as a
// native `<ul>` or `<h2>` there is kept.
private val RUNNING_TEXT_TAGS = setOf(
    "p", "h1", "h2", "h3", "h4", "h5", "h6", "pre", "code", "td", "th", "caption",
)

/**
 * Whether a generic element's block role ([BLOCK_ROLES]) is promoted to a
 * block — fed every element ahead of the decision, like
 * [CapturedDisplayReader]. A block in running text is no fixpoint: promoted,
 * `<p>Hello <span role="heading">World</span> end</p>` renders as
 * `Hello\n## World\n\nend`, which the next parse reads as three blocks (and
 * a cell there as a stray `|`). So a block role is promoted only outside
 * running text ([RUNNING_TEXT_TAGS], a role promoted to one —
 * [RUNNING_TEXT_ROLES] — or a leaf role left unpromoted), and a role holding
 * text ([LEAF_BLOCK_ROLES]) not on an element the capture laid out on a line
 * of text, an inline-level box (`inline`, `inline-block`, `inline-flex`, …).
 * A splitter ([isSplitter]) is never promoted. Not promoted, the element is
 * the generic container it otherwise is.
 *
 * [simplifyHtml] promotes by it, and `separateUnwrappedBlocks` asks it which
 * elements will come out as blocks, so the two agree on every promotion it
 * decides — though not on what becomes of an element left unpromoted, which
 * depends on the rest of simplify's rules (a ref the caller keeps, say).
 */
internal class BlockRoleContext {

    // per open element, whether its children sit in running text
    private val runningText = ArrayDeque<Boolean>()

    /** Whether the element most recently opened may promote a block role. */
    var promotes: Boolean = true
        private set

    /**
     * Opens [mark], laid out as [display], returning whether it is a generic
     * element whose block role is promoted to a block.
     */
    fun open(mark: SemanticEvent.Mark, display: CapturedDisplay): Boolean {
        val inRunningText = runningText.lastOrNull() ?: false
        // a splitter widget is never promoted: it stays a generic element
        val role = if (mark.isGenericContainer() && !mark.isSplitter()) mark.explicitRole() else null
        val blockRole = role in BLOCK_ROLES
        val box = (display as? Known)?.value
        // `inline`, `inline-block`, `inline-flex`, `inline-grid`, `inline-table`
        val onTextLine = box?.startsWith("inline") == true
        promotes = !inRunningText && !(onTextLine && role in LEAF_BLOCK_ROLES)
        val promoted = role != null && (!blockRole || promotes)
        runningText.addLast(
            inRunningText || mark.name in RUNNING_TEXT_TAGS ||
                    (blockRole && !promotes) || (promoted && role in RUNNING_TEXT_ROLES)
        )
        return blockRole && promotes
    }

    /** Closes the element most recently opened. */
    fun close() {
        runningText.removeLastOrNull()
    }

}

// The value of a range widget built on a generic element (a slider, a
// splitter, a progress bar): its state, like `aria-checked` is a checkbox's.
private val ARIA_VALUE = arrayOf("aria-valuenow", "aria-valuemin", "aria-valuemax", "aria-valuetext")

// Every `<dialog>` this operator emits is on screen, so it carries `open`.
private val DIALOG_SHOWN = mapOf("open" to "")

private val UNWRAPPED_TAGS = setOf(
    "body", "div", "span", "font", "center", "tt",
)

/**
 * Whether a `role` on this element may promote it: an element carrying no
 * semantics of its own, which would otherwise be unwrapped — a [UNWRAPPED_TAGS]
 * wrapper, or a custom element (a web component such as Material Web's
 * `md-list`, whose host carries its semantics only as a `role`), which the
 * catch-all unwraps. A native semantic tag is never overridden.
 */
internal fun SemanticEvent.Mark.isGenericContainer(): Boolean =
    name in UNWRAPPED_TAGS || name.isCustomElementName()

/**
 * Whether this is a separator the capture found actionable — a splitter
 * widget (ARIA: a focusable separator), never a thematic break, whether or not
 * the caller keeps its ref. [simplifyHtml] and [BlockRoleContext] (and so
 * `separateUnwrappedBlocks`) both ask it, so they agree on it being no block.
 */
internal fun SemanticEvent.Mark.isSplitter(): Boolean =
    explicitRole() == "separator" && this[AccessibilityAnnotations.REF] != null

/**
 * Whether this is a generic element with the `img` role, which [simplifyHtml]
 * turns into an image named after it, dropping its children.
 */
internal fun SemanticEvent.Mark.isImageRole(): Boolean =
    isGenericContainer() && explicitRole() == "img"

// The shape of a valid custom element name (HTML §4.13.2): a lowercase ASCII
// letter first and a hyphen somewhere, minus the SVG / MathML names of that
// shape the spec reserves.
private fun String.isCustomElementName(): Boolean =
    isNotEmpty() && this[0] in 'a'..'z' && '-' in this && this !in RESERVED_HYPHENATED_NAMES

private val RESERVED_HYPHENATED_NAMES = setOf(
    "annotation-xml", "color-profile", "font-face", "font-face-src",
    "font-face-uri", "font-face-format", "font-face-name", "missing-glyph",
)

/**
 * The level of a `role="heading"` element: its `aria-level` where that is an
 * integer of at least 1 (ARIA leaves an invalid one ignored), clamped to
 * Markdown's six levels, else ARIA's default level 2.
 */
private fun SemanticEvent.Mark.ariaHeadingLevel(): Int =
    this["aria-level"]?.trim()?.toIntOrNull()?.takeIf { it >= 1 }?.coerceAtMost(6) ?: 2

// Structural HTML5 elements + Markdown-equivalent block content.
// All get the same treatment: preserve the tag, retain `id` only.
private val PRESERVE_WITH_ID_TAGS = setOf(
    // structural
    "article", "aside", "footer", "header", "main", "nav", "section",
    "figure", "figcaption", "details", "summary", "address", "hgroup",
    "search",
    // Markdown-equivalent blocks
    "p", "blockquote", "pre", "hr", "br",
    "h1", "h2", "h3", "h4", "h5", "h6",
    "ul", "li",
    "table", "thead", "tbody", "tfoot", "tr",
    // A data table's accessible name. The renderer has no GFM syntax for it and
    // degrades it to the block before the table, but that decision needs the
    // mark to survive this far.
    "caption",
    "dl", "dt", "dd",
)

// The head children with a rule of their own, which the head-mode unwrap of an
// unrecognised head element must not shadow.
private val HEAD_METADATA_TAGS = setOf("title", "meta")

// The embedded-content elements that can embed a whole document, which a
// capture nests inside them (see the "frame" mode) — the same three the JS
// walker (`frameDocumentElement`) descends into, the legacy frameset `<frame>`
// included.
internal val FRAME_TAGS = setOf("iframe", "frame", "object")

// The capture's own bookkeeping (see [AccessibilityAnnotations]): stripped from
// a preserved svg element unless the caller asked for one through
// `keepAttributes`, the way every other preserved element only keeps them
// through `preserveAttrs`.
internal val CAPTURE_ANNOTATIONS = AccessibilityAnnotations.ALL +
        AccessibilityAnnotations.REF + AccessibilityAnnotations.REDACTED + AccessibilityAnnotations.CAPTURE

/**
 * The annotations that carry no content of the element they sit on: downstream
 * layout metadata ([AccessibilityAnnotations.DISPLAY] — the whitespace and
 * box-separation operators read it, the capture records it on every element)
 * rather than something a reader of the output needs. Alone they neither
 * promote an unwrapped wrapper to a preserved one ([simplifyHtml]) nor stop
 * Markdown from expressing an emphasis element ([expressEmphasisInMarkdown]) —
 * both ask [carriesContentAttribute], so the two cannot drift when an
 * annotation joins this set.
 */
internal val CONTENTLESS_ANNOTATIONS: Set<String> = setOf(AccessibilityAnnotations.DISPLAY)

/**
 * Whether these attributes hold one that is content — anything but the
 * [CONTENTLESS_ANNOTATIONS] — and so must survive in the output: a caller
 * keep-attribute, an actionable ref, an `id`.
 */
internal fun Map<String, String>.carriesContentAttribute(): Boolean =
    keys.any { it !in CONTENTLESS_ANNOTATIONS }

/**
 * Whether this mark is a hyperlink rather than a placeholder `<a>`: an `<a>`
 * without an `href` attribute represents a placeholder for where a link might
 * otherwise have been (HTML §4.5.1) — a tag list, a scripting hook. Only the
 * attribute's *absence* counts: an empty `href=""` resolves to the current
 * document and is a real, if useless, link.
 */
internal fun SemanticEvent.Mark.isHyperlink(): Boolean = "href" in attributes

/**
 * Whether this placeholder `<a>` is a named-anchor target: fragment navigation
 * resolves a `#name` against an element's `id` and, for an `<a>` alone, its
 * `name` (HTML "find a potential indicated element"), so a non-blank one of
 * either makes it a place a link can point at (issue #138).
 *
 * A scripted control's `id` is a hook for code (Bing's
 * `<a id="sw_clx" role="button" tabindex="0">`), not a target, so an anchor is
 * none when any of these gives it away (issue #196):
 * - the capture's actionable verdict ([AccessibilityAnnotations.REF]), read
 *   even when the caller did not keep the ref, since it is a fact about the
 *   element. The capture gives a ref to whatever Blink reports focusable or
 *   gives an actionable role, so a ref mostly repeats a signal below — but not
 *   always: an editing host (`contenteditable`) is focusable with none of
 *   them, as may be whatever else Blink makes focusable. A ref that a negative
 *   `tabindex` alone explains does not count, though: Blink reports
 *   `tabindex="-1"` focusable, so every captured skip-link target carries one;
 * - an ARIA role ([explicitRole]): a role on a placeholder anchor exists only to
 *   expose it as a widget. Any recognised role counts, `presentation` / `none`
 *   included (nothing about a plain target needs one), while a token the
 *   browser skips as unknown is no role at all;
 * - a `tabindex` that puts it in the tab order ([isTabbableByTabindex]) — not
 *   a negative one, the skip-link idiom `<a id="main-content" tabindex="-1">`
 *   whose whole point is to be a fragment target focus can move to;
 * - an event handler content attribute ([EVENT_HANDLER_ATTRIBUTES]).
 */
private fun SemanticEvent.Mark.isFragmentTarget(): Boolean {
    if (AccessibilityAnnotations.REF in attributes && !hasNegativeTabindex()) return false
    if (explicitRole() != null || isTabbableByTabindex()) return false
    if (attributes.keys.any { it.asciiLowercase() in EVENT_HANDLER_ATTRIBUTES }) return false
    return this["id"]?.isHtmlBlank() == false || this["name"]?.isHtmlBlank() == false
}

/**
 * The event handler content attributes of HTML (`GlobalEventHandlers`,
 * `WindowEventHandlers`, `DocumentAndElementEventHandlers`), plus the pointer,
 * touch, animation and transition handlers browsers also accept as attributes.
 * A list rather than an `on…` prefix test, which also matches attributes that
 * handle nothing (`only`, `onboarding-step`); a handler missing here only lets
 * a scripted anchor through as a target, never drops a real one.
 */
private val EVENT_HANDLER_ATTRIBUTES: Set<String> = listOf(
    "abort", "afterprint", "animationcancel", "animationend", "animationiteration",
    "animationstart", "auxclick", "beforecopy", "beforecut", "beforeinput",
    "beforematch", "beforepaste", "beforeprint", "beforetoggle", "beforeunload",
    "blur", "cancel", "canplay", "canplaythrough", "change", "click", "close",
    "contextlost", "contextmenu", "contextrestored", "copy", "cuechange", "cut",
    "dblclick", "drag", "dragend", "dragenter", "dragleave", "dragover",
    "dragstart", "drop", "durationchange", "emptied", "ended", "error", "focus",
    "focusin", "focusout", "formdata", "gotpointercapture", "hashchange",
    "input", "invalid", "keydown", "keypress", "keyup", "languagechange", "load",
    "loadeddata", "loadedmetadata", "loadstart", "lostpointercapture", "message",
    "messageerror", "mousedown", "mouseenter", "mouseleave", "mousemove",
    "mouseout", "mouseover", "mouseup", "mousewheel", "offline", "online",
    "pagehide", "pagereveal", "pageshow", "pageswap", "paste", "pause", "play",
    "playing", "pointercancel", "pointerdown", "pointerenter", "pointerleave",
    "pointermove", "pointerout", "pointerover", "pointerrawupdate", "pointerup",
    "popstate", "progress", "ratechange", "rejectionhandled", "reset", "resize",
    "scroll", "scrollend", "search", "securitypolicyviolation", "seeked",
    "seeking", "select", "selectionchange", "selectstart", "slotchange",
    "stalled", "storage", "submit", "suspend", "timeupdate", "toggle",
    "touchcancel", "touchend", "touchmove", "touchstart", "transitioncancel",
    "transitionend", "transitionrun", "transitionstart", "unhandledrejection",
    "unload", "volumechange", "waiting", "webkitanimationend",
    "webkitanimationiteration", "webkitanimationstart", "webkittransitionend",
    "wheel",
).mapTo(HashSet()) { "on$it" }

// The short LLM-facing name of [AccessibilityAnnotations.REDACTED] on a form
// control whose secret value the capture left out (`filled` / `empty`).
private const val REDACTED_ATTRIBUTE = "redacted"

// Embedded content elements and the attributes naming what they embed. The
// dimensions (`width`/`height`) are presentational and dropped; `title` /
// `aria-label` arrive via preserveAttrs' ARIA keep-set.
private val EMBEDDED_CONTENT_ATTRS: Map<String, Array<String>> = mapOf(
    // no `srcdoc`: a srcdoc frame is same-origin by definition, so a capture
    // already nests the document it describes inside the `iframe` and it is
    // rendered in place — the attribute would repeat the whole document as an
    // escaped HTML string on the tag
    "iframe" to arrayOf("id", "src", "name", "title"),
    "frame" to arrayOf("id", "src", "name", "title"),
    "video" to arrayOf("id", "src", "poster", "controls", "title"),
    "audio" to arrayOf("id", "src", "controls", "title"),
    "object" to arrayOf("id", "data", "type", "name", "title"),
    "embed" to arrayOf("id", "src", "type", "title"),
)

// The attributes of [EMBEDDED_CONTENT_ATTRS] holding a URL (a `title` reading
// "Data: …" is no `data:` URI).
private val EMBEDDED_URL_ATTRS = setOf("src", "poster", "data")

private val FORM_ELEMENT_ATTRS: Map<String, Array<String>> = mapOf(
    "form" to arrayOf("id", "action", "method", "enctype", "name", "target"),
    "input" to arrayOf("id", "type", "name", "value", "placeholder", "required",
        "checked", "disabled", "readonly", "min", "max", "step", "pattern", "list"),
    "textarea" to arrayOf("id", "name", "placeholder", "required", "disabled",
        "readonly", "rows", "cols"),
    "select" to arrayOf("id", "name", "required", "multiple", "disabled"),
    "option" to arrayOf("value", "selected", "disabled", "label"),
    "optgroup" to arrayOf("label", "disabled"),
    "button" to arrayOf("id", "type", "name", "value", "disabled"),
    "label" to arrayOf("id", "for"),
    "fieldset" to arrayOf("id", "name", "disabled"),
    "legend" to arrayOf("id"),
    "datalist" to arrayOf("id"),
    "output" to arrayOf("id", "name", "for"),
    "progress" to arrayOf("value", "max"),
    "meter" to arrayOf("value", "min", "max", "low", "high", "optimum"),
)

// ARIA attributes worth keeping for an LLM-driven agent: the accessible name
// (`aria-label`) plus actionable state / affordances. Merged into every
// preserved element's attribute set by [preserveAttrs]. Deliberately excluded:
// id-reference attributes (`aria-labelledby`/`describedby`/`controls` — opaque
// without resolving the referenced element, a DOM-walk concern), live-region
// plumbing, and positional/structural aria (redundant with the rendered
// structure). `aria-hidden` is handled separately as a subtree drop.
private val ARIA_KEEP = arrayOf(
    "aria-label", "aria-expanded", "aria-haspopup", "aria-current",
    "aria-checked", "aria-selected", "aria-pressed", "aria-disabled",
    // Separates a blocking modal from an ordinary in-page dialog — the one
    // state that changes what a reader (or an agent) should do about it.
    "aria-modal",
)

// Technical `<meta name>` values that carry no content signal for an LLM and
// only inflate the frontmatter: rendering hints, crawler / verification
// directives, and platform tile metadata. Dropped from the extracted metadata.
// A denylist (rather than an allowlist) keeps unknown-but-possibly-useful names
// — `description`, `keywords`, `author`, `og:*`, `article:*`, … — by default.
// Takes the name already ASCII-lowercased.
private fun isNoiseMetaName(normalizedName: String): Boolean =
    normalizedName in NOISE_META_NAMES
            || NOISE_META_PREFIXES.any { normalizedName.startsWith(it) }
            || normalizedName.endsWith("-verification")
            || normalizedName.endsWith("-verify")
            || normalizedName.startsWith("verify-")

private val NOISE_META_NAMES = setOf(
    "viewport", "referrer", "generator", "theme-color", "color-scheme",
    "format-detection", "tdm-reservation", "robots", "googlebot", "bingbot",
    "rating", "google", "csrf-token", "csrf-param", "build", "revision",
    "mobile-web-app-capable",
)

private val NOISE_META_PREFIXES = setOf(
    "msapplication-", "apple-", "mobile-web-app-",
)
