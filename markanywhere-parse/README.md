# markanywhere-parse

Streaming parser that turns a `Flow<String>` of source chunks into a `Flow<SemanticEvent>`.

The parser targets [GitHub Flavored Markdown](https://github.github.com/gfm/) (GFM)
as its compatibility baseline, with extensions for embedded HTML/XML and custom
namespaced markup tags.

## `isTagged` semantics

Every `Mark` and `Unmark` event carries an `isTagged` boolean. The parser sets it
according to the **origin** of the event in the source:

- `isTagged = false` — the event was derived from Markdown syntax. Examples:
  `*text*` → `<em>`, `# Heading` → `<h1>`, `    code` → `<pre><code>`,
  `- item` → `<ul><li>`.
- `isTagged = true` — the event was produced from an actual HTML/XML tag literally
  present in the source. Examples: `<em>text</em>`, `<div>...</div>`,
  `<my:tag attr="x">...</my:tag>`.

Tests therefore use the plain `semanticEvents { ... }` builder (which defaults to
`tagged = false`) for any expectation derived from Markdown syntax, and
`semanticEvents(tagged = true) { ... }` (or per-call `mark(name, isTagged = true)`)
only when the expectation models an embedded HTML/XML construct.

See [the project root README](../README.md) for the broader rationale behind the
`SemanticEvent` model.

## Extensions beyond GFM

The parser supports several features beyond the GFM spec:

### Highlight (`==text==`)

Double-equals delimiters emit `<mark>`:

```markdown
This is ==highlighted== text.
```

→ `<p>This is <mark>highlighted</mark> text.</p>`

### Superscript (`^text^`)

Caret delimiters emit `<sup>`:

```markdown
E=mc^2^
```

→ `<p>E=mc<sup>2</sup></p>`

### Inline math (`$…$`)

Single-dollar delimiters emit `<math>`. Opening only triggers when the character after `$` is a letter, `\`, or `{` — so bare currency (`$5`) and punctuation (`$.;'`) stay as plain text:

```markdown
Einstein's $E=mc^2$ equation.
```

→ `<p>Einstein's <math>E=mc^2</math> equation.</p>`

### Display math (`$$…$$`)

A `$$` fence on its own line opens a `<math display="block">` block:

````markdown
$$
\frac{a}{b} = c
$$
````

→ `<math display="block">\frac{a}{b} = c</math>`

### Front matter (YAML)

A `---` fence at the very start of the document is captured as a `frontmatter` block when the second line is a mapping key — an identifier such as `title:` / `date-published:` / `page.section:` (any letters), or a quoted key such as `"og:title":` — followed by `:` and whitespace or the end of the line (`isYamlKeyLine` in `markanywhere-yaml`, which its writer also honours when quoting keys).
A front matter is therefore always a mapping: `---` followed by `- item` is a thematic break and a list, as it is in Markdown, so a `frontmatter` holding a root sequence has no round-trip.
If the second line does not match (prose, a `# heading`, a comment, a URL), the fence falls through to a thematic break as normal Markdown.
Only YAML is recognised; a `+++` (TOML) fence is ordinary Markdown.

The body is parsed into **structured events**, not kept as text:

```markdown
---
title: My Post
date: 2026-05-10
draft: true
tags: [kotlin, markdown]
author:
  name: Alice
---

Normal Markdown content here.
```

→

```text
Mark("frontmatter")
  Mark("entry", key="title")                    Text("My Post")   Unmark("entry")
  Mark("entry", key="date", type="timestamp")   Text("2026-05-10") Unmark("entry")
  Mark("entry", key="draft", type="bool")       Text("true")      Unmark("entry")
  Mark("entry", key="tags")
    Mark("item") Text("kotlin") Unmark("item")
    Mark("item") Text("markdown") Unmark("item")
  Unmark("entry")
  Mark("entry", key="author")
    Mark("entry", key="name") Text("Alice") Unmark("entry")
  Unmark("entry")
Unmark("frontmatter")
```

followed by the regular document events.
The YAML itself — the `entry` / `item` vocabulary, the supported subset and the verbatim fallback for anything outside it — is [`markanywhere-yaml`](../markanywhere-yaml/README.md), which this parser feeds the body lines of the block; the `frontmatter` wrapper, the fences and the detection rule above are what this module adds.
`entry` / `item` are Markdown-native only inside a `frontmatter`; `renderMarkdown()` writes the block back as YAML, and `renderHtml()` renders it as an ordinary element tree.

### DOCTYPE declaration (`<!DOCTYPE …>`)

A CommonMark §4.6 type-4 declaration that case-insensitively starts with `<!DOCTYPE` is emitted structurally as a `doctype` mark instead of the GFM raw-HTML pass-through:

```html
<!DOCTYPE html>
```

→ `Mark("doctype", isTagged=true)` + `Text("html")` + `Unmark("doctype", isTagged=true)`

The content text is everything between `<!DOCTYPE` and the closing `>`, with the whitespace run immediately after the keyword stripped (so `<!DOCTYPE   html>` and `<!DOCTYPE\thtml>` both yield `"html"`). Multi-line declarations preserve continuation-line whitespace verbatim, joined by `\n`. Generic type-4 declarations that are not DOCTYPE (e.g. `<!ENTITY …>`) still pass through as raw text.

### Namespaced custom tags (`<ns:tag …>`)

Any `<namespace:tagname attr="value">` / `</namespace:tagname>` pair in the source passes through as `Mark`/`Unmark` events with `isTagged = true` and fully parsed attributes. This lets you embed custom structured markup in a Markdown document without any parser changes — your downstream renderer handles the semantics:

```html
<myapp:card title="Getting started">
Normal **Markdown** content inside the card.
</myapp:card>
```

→ `Mark("myapp:card", isTagged=true, attributes={"title": "Getting started"})` … content events … `Unmark("myapp:card", isTagged=true)`

### Fenced code info string (`data-info`)

The first word of a fenced code block's info string becomes the `language-…` class of the `code` mark, as in GFM.
The rest of the info string is kept verbatim (trimmed, with backslash escapes and character references decoded) as the `data-info` attribute, uninterpreted, so a downstream transform can read it and the Markdown renderer writes it back:

````markdown
```kotlin title="Hello.kt"
fun main() {}
```
````

→ `Mark("code", attributes={"class": "language-kotlin", "data-info": "title=\"Hello.kt\""})` … content … `Unmark("code")`

## Divergences from GFM

`markanywhere-parse` is a streaming parser whose primary use case is rendering
LLM output token-by-token. Strict CommonMark/GFM conformance in some places
requires unbounded look-ahead, which translates into user-visible latency in an
interactive session. Where the spec and the streaming model conflict, the parser
prefers low latency and emits eagerly. Each divergence is exercised by a test
named `DIVERGENCE - …` so the deviation is explicit and reviewable.

### Block structure does not reset inline state (GFM §3.1, example 12)

GFM specifies that block-structure indicators take precedence over inline
indicators, e.g. `` `one `` on one list item and `` two` `` on the next must
remain literal backticks rather than forming a code span. Honoring this rule
requires buffering every potential inline opener until the enclosing block ends.

We instead emit inline events as soon as a matching pair is seen, even when the
pair straddles a block boundary. In the pathological case the visual nesting may
disagree with GFM, but in practice LLM output never produces unmatched inline
markers across block boundaries.

See `Gfm_03_01_Test.kt`.

### Setext headings are not supported (GFM §4.3)

GFM allows headings written as a content line followed by an underline of `=`
(level 1) or `-` (level 2). The first line is indistinguishable from a paragraph
until the next line arrives, so honoring setext requires holding the entire
first line before emitting anything.

`markanywhere-parse` only recognizes ATX headings (`# Foo`, `## Bar`, …). A line
of `=` or `-` characters following text is parsed as a paragraph followed by a
thematic break (for `-`) or as ordinary paragraph content (for `=`).

A side benefit: the `---` ambiguity between a setext underline and a thematic
break disappears — `---` always means thematic break.

### Forward reference links not supported (GFM §4.7)

GFM allows `[label]: url "title"` definitions to appear *anywhere* in the
document, including after the references that use them. Resolving forward
references requires buffering the entire document so that a usage emitted
before its definition can be retroactively rewritten — incompatible with the
append-only stream.

Back-references **do** work: a `[text][label]` / `[label][]` / `[label]`
shortcut that appears *after* its definition resolves correctly. Only
single-line definition shapes are recognized (multi-line label, dest on next
line, or multi-line title are not). A usage that appears before its definition,
or a multi-line definition shape, emits its source text as literal characters.

### Lists are always rendered as loose (GFM §5.3)

GFM distinguishes "tight" lists (item content emitted directly) from "loose"
lists (item content wrapped in `<p>`). A list is loose iff any item is separated
from another by a blank line, which can only be decided after the entire list
has been seen.

`markanywhere-parse` always emits list items as if the list were loose, wrapping
their content in `<p>` regardless of blank-line layout in the source. This keeps
each item's events emittable as soon as the item itself is parsed.

### Disallowed raw HTML is dropped, not escaped (GFM §6.11)

GFM's disallowed-raw-HTML extension neutralizes dangerous tags (`script`,
`style`, `textarea`, `title`, `iframe`, `xmp`, `noembed`, `noframes`,
`plaintext`) by **escaping** them to visible text (`<script>` renders as
`&lt;script>`).

`markanywhere-parse` instead **drops** such a tag and its raw-text body
entirely. The primary use case is feeding rendered DOM / HTML to an LLM, where a
neutralized-but-visible `<script>{…serialized state…}</script>` is pure noise
that floods the context. At a block boundary these tags open a type-1 HTML block
that is emitted structurally (and dropped by `simplifyHtml` downstream); a tag
encountered mid-line (as in minified `outerHTML`) is dropped by the inline
parser. The skip is bounded to a single line — an *unclosed* disallowed opener
drops only the rest of its line — so it never buffers past a soft break.

`iframe` is the exception at a block boundary: GFM lists it for sanitisation,
but its content model is ordinary markup,
and the HTML→Markdown pipeline renders the document a same-origin frame embeds inside its `<iframe>` tag,
so a block-level `<iframe>` is a structural HTML block like `<div>` (its content is parsed as Markdown) and reads back as the same events.
A mid-line `<iframe>` is still dropped.

See `Gfm_06_11_Test.kt` (ex 657) and `HtmlParsingTest.kt` (Places 13–18).