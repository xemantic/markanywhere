# markanywhere

Incremental Markdown parser that emits streams of semantic events, plus tools to manipulate them — designed for real-time rendering of streamed LLM output.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/com.xemantic.markanywhere/markanywhere">](https://central.sonatype.com/artifact/com.xemantic.markanywhere/markanywhere)
[<img alt="GitHub Release Date" src="https://img.shields.io/github/release-date/xemantic/markanywhere">](https://github.com/xemantic/markanywhere/releases)
[<img alt="license" src="https://img.shields.io/github/license/xemantic/markanywhere?color=blue">](https://github.com/xemantic/markanywhere/blob/main/LICENSE)

[<img alt="GitHub Actions Workflow Status" src="https://img.shields.io/github/actions/workflow/status/xemantic/markanywhere/build-main.yml">](https://github.com/xemantic/markanywhere/actions/workflows/build-main.yml)
[<img alt="GitHub branch check runs" src="https://img.shields.io/github/check-runs/xemantic/markanywhere/main">](https://github.com/xemantic/markanywhere/actions/workflows/build-main.yml)
[<img alt="GitHub commits since latest release" src="https://img.shields.io/github/commits-since/xemantic/markanywhere/latest">](https://github.com/xemantic/markanywhere/commits/main/)
[<img alt="GitHub last commit" src="https://img.shields.io/github/last-commit/xemantic/markanywhere">](https://github.com/xemantic/markanywhere/commits/main/)

[<img alt="GitHub contributors" src="https://img.shields.io/github/contributors/xemantic/markanywhere">](https://github.com/xemantic/markanywhere/graphs/contributors)
[<img alt="GitHub commit activity" src="https://img.shields.io/github/commit-activity/t/xemantic/markanywhere">](https://github.com/xemantic/markanywhere/commits/main/)
[<img alt="GitHub code size in bytes" src="https://img.shields.io/github/languages/code-size/xemantic/markanywhere">]()
[<img alt="GitHub Created At" src="https://img.shields.io/github/created-at/xemantic/markanywhere">](https://github.com/xemantic/markanywhere/commits)
[<img alt="kotlin version" src="https://img.shields.io/badge/dynamic/toml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fxemantic%2Fmarkanywhere%2Fmain%2Fgradle%2Flibs.versions.toml&query=versions.kotlin&label=kotlin">](https://kotlinlang.org/docs/releases.html)
[<img alt="discord users online" src="https://img.shields.io/discord/811561179280965673">](https://discord.gg/vQktqqN2Vn)
[![Bluesky](https://img.shields.io/badge/Bluesky-0285FF?logo=bluesky&logoColor=fff)](https://bsky.app/profile/xemantic.com)

## Use cases

### Markdown Parsing

```kotlin
val markdown = """
# Hello

A *streaming* parser, <b>live</b>.
"""

flowOf(markdown).parse().collect {
    println(it)
}
```

Will print:

```text
{"type":"mark","name":"h1"}
{"type":"text","text":"Hello"}
{"type":"unmark","name":"h1"}
{"type":"mark","name":"p"}
{"type":"text","text":"A"}
{"type":"text","text":" "}
{"type":"mark","name":"em"}
{"type":"text","text":"streaming"}
{"type":"unmark","name":"em"}
{"type":"text","text":" parser,"}
{"type":"text","text":" "}
{"type":"mark","name":"b","tagged":true}
{"type":"text","text":"live"}
{"type":"unmark","name":"b","tagged":true}
{"type":"text","text":"."}
{"type":"unmark","name":"p"}
```

The stream is append-only: each event is emitted as soon as the parser commits to it, so `<h1>` opens before `Hello` arrives and `<em>` opens the moment the `*` resolves.
The Markdown `*streaming*` and the literal `<b>` tag produce the same kind of `mark`/`unmark` events — the only difference is `"tagged":true`, flagging the `b` as real HTML in the source rather than Markdown-derived (the `em`, being Markdown, omits it).

> Backed by the first test in [`MarkanywhereParserTest`](markanywhere-parse/src/commonTest/kotlin/MarkanywhereParserTest.kt) — `should parse the README parsing example`.

### Rendering Markdown as HTML

```kotlin
val html = flowOf(markdown)
    .parse()
    .render()
println(html)
```

Will print:

```text
<h1>
  Hello
</h1>
<p>
  A <em>streaming</em> parser, <b>live</b>.
</p>
```

> Backed by the first test in [`SemanticEventsRenderingTest`](markanywhere-render/src/commonTest/kotlin/SemanticEventsRenderingTest.kt) — `should render the README HTML example`.

### Wrapping parsed Markdown in a complete HTML document

`wrapInHtmlDocument()` (in `markanywhere-html`) wraps the event stream in an `html`/`head`/`body` structure, populating the `head` from a leading front matter block: `title` becomes `<title>`, `lang` becomes the `<html lang>` attribute, and every other flat key becomes a `<meta name content>` — the inverse of `simplifyHtml`'s `<head>`-to-front-matter extraction.
Keys are read ASCII case-insensitively, as HTML reads `<meta>` names: a `Title` key is the title.
Of duplicate keys the later non-blank one wins, as front matter readers (Jekyll, PyYAML) resolve them, except that the lowercase spelling beats a variant in another letter case — `simplifyHtml` instead keeps the first of duplicate `<meta>` names, as HTML does.
The two round-trip up to what they normalise or discard as carrying nothing for a reader: blank, nested and null values, technical noise names (`viewport`, `robots`, …), and application state (a JSON object, an opaque over-long blob) are dropped, case-variant keys are merged, `title` and `lang` come back spelled in lowercase, the title's whitespace is collapsed as `document.title` reads it, and a typed scalar comes back as a string.

```kotlin
val document = """
---
title: Hello
author: Alice
---
# Heading
"""
val html = flowOf(document)
    .parse()
    .wrapInHtmlDocument()
    .renderHtml()
println(html)
```

Will print:

```text
<html>
  <head>
    <title>Hello</title>
    <meta name="author" content="Alice"/>
  </head>
  <body>
    <h1>
      Heading
    </h1>
  </body>
</html>
```

Without a front matter block the `head` is empty and body content streams through untouched; only top-level scalar entries feed the `head` — a nested mapping, a sequence or a null value is skipped gracefully.

The front matter itself is not an opaque string: the parser turns the YAML into events — an untagged `frontmatter` mark holding one `entry` mark (with a `key` attribute) per mapping entry, `item` marks for sequence elements, the scalar as text, and a `type` attribute (`bool`, `int`, `float`, `null`, `timestamp`) on non-string scalars — so metadata is queried and transformed with the same machinery as the rest of the stream, and `renderMarkdown()` writes it back as YAML.
See [markanywhere-parse/README.md](markanywhere-parse/README.md#front-matter-yaml) for the detection rule and [markanywhere-yaml/README.md](markanywhere-yaml/README.md) for the vocabulary and the supported YAML subset — the codec is its own module, `parseYaml()` / `renderYaml()` work on any YAML document.

For a document that carries no front matter (or one without a `title`, or with an empty one), `ensureFrontmatterTitle()` derives the missing `title` from the first `h1` — synthesizing a default front matter when none exists — so `parse().ensureFrontmatterTitle().wrapInHtmlDocument()` always produces a `<title>` for a document opening with a heading.

> Backed by [`WrapInHtmlDocumentTest`](markanywhere-html/src/commonTest/kotlin/WrapInHtmlDocumentTest.kt) — `should wrap parsed Markdown in a complete HTML document`.

### Converting HTML to Markdown

Because the same `SemanticEvent` stream can carry pure HTML (everything `isTagged = true`), the pipeline runs in reverse too: feed a real page's DOM — presentational wrappers, icon fonts, tracking scripts and all — and get clean Markdown back, ideal for handing a web page to an LLM.

```kotlin
val page = semanticEvents(tagged = true) {
    "body" {
        "h1" { +"Weather" }
        "p" {
            "i"("class" to "fa-solid fa-sun") { }
            +" Sunny and "
            "strong" { +"warm" }
            +" today — see the "
            "a"("href" to "https://example.com/forecast") { +"forecast" }
            +"."
        }
        "script" { +"track('view')" }
    }
}
val markdown = page
    .transformHtmlToMarkdown()
    .renderMarkdown() 
println(markdown)
```

Will print:

```markdown
# Weather

☀️ Sunny and **warm** today — see the [forecast](https://example.com/forecast).
```

`transformHtmlToMarkdown()` (in `markanywhere-html`) is a fixed chain of stream operators: `resolveIcons()` maps icon-font glyphs to emoji (`fa-sun` → ☀️), `simplifyHtml()` unwraps the presentational `<body>` and drops the `<script>` noise while keeping semantic tags and link `href`s (`<b>`/`<i>`/`<s>`/`<strike>` become `**…**`/`*…*`/`~~…~~`, the way the web actually uses them, unless they wrap blocks or carry an actionable ref), blank inline formatting and structural whitespace are dropped, and `encodeActionableRefs()` runs last; `renderMarkdown()` then serializes the result.
Each operator is a plain `Flow<SemanticEvent>` extension, so you can compose your own subset — the module also ships `applyAccessibility()` (honour the browser's hidden-subtree and layout-table verdicts) for when you start from a raw capture.

The input here is built by hand, but in practice it comes from a captured page: [`markanywhere-dump`](markanywhere-dump) injects `window.markanywhere.dump()` into any browser, and [`markanywhere-browse`](markanywhere-browse) drives a real Chrome over CDP to produce a `SemanticEventDump`.
That capture stamps every actionable element with a reference, and the final `encodeActionableRefs()` step turns those into `[forecast](ref:7:https://…)`-style links (a no-op here, since the hand-built input carries no refs) — so an agent can read the Markdown and then click an element back on the live page by its `ref`.
See [`markanywhere-browse`](markanywhere-browse/README.md).

This actionable-ref encoding is the default (`refMode = RefMode.ENCODE`).
Pass `transformHtmlToMarkdown(refMode = RefMode.STRIP)` instead for a clean, standard Markdown dump: the refs are dropped from `simplifyHtml`'s keep-set and `encodeActionableRefs()` is skipped, so no `ref:`/`ref="…"` appears anywhere and links carry only their real `href`.

> Backed by the first test in [`HtmlToMarkdownTest`](markanywhere-html/src/commonTest/kotlin/HtmlToMarkdownTest.kt) — `should convert the README HTML to Markdown example`.

### Rendering Markdown as DOM (Kotlin JS)

```kotlin
val markdownFlow = flowOf(markdown)
document.body!!.appendSemanticEvents(
    markdownFlow.parse()
)
```

Renders equivalent HTML into the browser's DOM tree.

Note: Typically `markdownFlow: Flow<String>` represents a Markdown text stream, for example from LLM inference.

> Backed by the first test in [`AppendSemanticEventsTest`](markanywhere-js/src/jsTest/kotlin/AppendSemanticEventsTest.kt) — `should append the README DOM example`.

### Rendering Markdown with Compose Multiplatform

```kotlin
@Composable
fun Answer(tokens: Flow<String>) {
    val events = remember(tokens) { tokens.parse() }
    Markanywhere(events)
}
```

Renders the Markdown with Material 3 as it streams in — only the growing end of the document recomposes, at most once per frame.
See [`markanywhere-compose`](markanywhere-compose/README.md) for lazy lists, styling and replacing the rendering of each kind of block.

> Backed by [`MarkanywhereUiTest`](markanywhere-compose/src/jvmTest/kotlin/MarkanywhereUiTest.kt) — `should render the README example`.

### Transforming the event stream

```kotlin
val transformed = flowOf(markdown)
    .parse()
    .transform {
        match("h1") { "h2" { children() } } // re-emit <h1> as <h2>, keeping its content
        match("em") { "strong" { children() } } // re-emit <em> as <strong>
        passthrough() // copy every other mark and its text verbatim
    }
    .render()
println(transformed)
```

Will print:

```text
<h2>
  Hello
</h2>
<p>
  A <strong>streaming</strong> parser, <b>live</b>.
</p>
```

Each `match` is like an XSLT template: it selects marks by name (`"em"`), by the `"*"` wildcard, or by a predicate over the mark's attributes (`match({ name == "p" && this["role"] == "note" })`), and emits replacement marks and text in their place.
`children()` mirrors `<xsl:apply-templates/>` — it descends into the matched subtree, and only there: an unmatched mark stops traversal unless a `"*"` rule opts into transparent descent.
Raw text survives at exactly one place — a `matchText { +it }` rule — so `children()` alone never leaks text.
Rules are tried in registration order with the first match winning, which is why the specific rules above sit ahead of `passthrough()`, the catch-all that copies every remaining mark (preserving its `isTagged` origin) and its text verbatim — here the literal `<b>` flows through untouched while the Markdown `*streaming*` is rewritten to `<strong>`.

Because the rule sets are plain extension functions, they compose — `transform { demoteHeadings(); emphasizeToStrong(); passthrough() }`.
The block also runs per collection, so stateful rule sets stay correct when a flow is collected more than once: a sequence counter, text captured for an `afterClose { … }` summary emitted once the subtree closes, or a mode-scoped sub-pipeline (`children(mode = "capture")` routing a subtree to its own set of rules).
Where `afterClose { … }` lands after the matched mark's close, `defer { … }` runs at the same moment but splices its output into the deferred stream at the call's position — e.g. a table of contents collected from the headings, emitted as an `aside` between `</main>` and `</body>`.
The same machinery normalizes HTML down to Markdown (`simplifyHtml()` in `markanywhere-html`), redacts spans, or routes a tagged block to a separate sink.

> Backed by the first test in [`TransformerTest`](markanywhere-transform/src/commonTest/kotlin/TransformerTest.kt) — `should transform the README example`.
> The remaining tests there exercise each DSL feature mentioned above.

### Asserting event streams in tests

The same `semanticEvents { }` builder used to feed the renderer also describes an **expected** stream, so a parser/transformer test reads like the output it asserts:

```kotlin
@Test
fun `should parse the greeting`() = runTest {
    // given
    val markdownFlow = flowOf(markdown)
    
    // when
    val events = markdownFlow.parse()
        
    // then
    events.mergeAdjacentText() sameAs semanticEvents {
        "h1" { +"Hello" }
        "p" {
            +"A "
            "em" { +"streaming" }
            +" parser, "
            tag("b") { +"live" }
            +"."
        }
    }
}
```

- `semanticEvents { }` builds a `Flow<SemanticEvent>` from a tree-shaped DSL: `"name" { … }` opens a Markdown-derived mark, `tag("name") { … }` opens an HTML-tagged one (`isTagged = true`), and `+"…"` emits text.
- `sameAs` is a `suspend infix` that compares two event flows by serializing each to JSON lines — a mismatch prints a readable line diff.
- The parser fragments paragraph text on word boundaries (note the separate `"A"`, `" "`, `" parser,"` events in the parsing output above), so `mergeAdjacentText()` coalesces adjacent text events first, keeping the expectation concise.

`semanticEvents` and `mergeAdjacentText` ship in `markanywhere-flow`; `sameAs` ships in `markanywhere-test`:

```kotlin
testImplementation("com.xemantic.markanywhere:markanywhere-test:0.1.3")
```

> This is the exact pattern behind every "Backed by …" test linked above.

## Supported Markdown features

GFM is the dialect LLMs were trained on, which is why we take it as the baseline — not as a conformance target.
The parser diverges where spec-correct behaviour would force buffering past the next emitted event (which would break streaming, the whole point of the library), and those divergent shapes are ones LLMs effectively never emit.
The long-term aim is a separate spec, anchored on this parser, defined to fit the streaming model rather than the document model.

### GFM baseline

| Feature                    | Syntax                                                                                          |
|----------------------------|-------------------------------------------------------------------------------------------------|
| ATX headings               | `# H1` … `###### H6`                                                                            |
| Paragraphs                 | plain text blocks                                                                               |
| Hard line break            | two trailing spaces or `\` before newline                                                       |
| Thematic break             | `---` / `***` / `___`                                                                           |
| Fenced code block          | ` ```lang ` … ` ``` `                                                                           |
| Indented code block        | 4-space indent                                                                                  |
| Block quote                | `> text`                                                                                        |
| Unordered list             | `- item` / `* item` / `+ item`                                                                  |
| Ordered list               | `1. item`                                                                                       |
| Task list                  | `- [x] done` / `- [ ] todo`                                                                     |
| Table                      | `\| col \| col \|` with separator row                                                           |
| Inline code                | `` `code` ``                                                                                    |
| Strong                     | `**bold**` or `__bold__`                                                                        |
| Emphasis                   | `*italic*` or `_italic_`                                                                        |
| Strikethrough              | `~~text~~`                                                                                      |
| Inline link                | `[text](url)` / `[text](url "title")`                                                           |
| Inline image               | `![alt](src)`                                                                                   |
| Autolink                   | `<https://example.com>` / `<user@example.com>`                                                  |
| Extended autolink          | `www.example.com` / `https://…` (GFM §6.9)                                                      |
| Raw HTML (block)           | HTML type 1–7 blocks pass through                                                               |
| Raw HTML (inline)          | `<tag attr="val">…</tag>`                                                                       |
| Entity references          | `&amp;` / `&#42;` / `&#x2A;`                                                                    |
| Backslash escapes          | `\*` → literal `*`                                                                              |
| Link reference definitions | `[label]: url "title"` (back-references only — see [divergences](markanywhere-parse/README.md)) |

### Extensions beyond GFM

| Feature             | Syntax                               | Output element                        |
|---------------------|--------------------------------------|---------------------------------------|
| Highlight           | `==text==`                           | `<mark>`                              |
| Superscript         | `^text^`                             | `<sup>`                               |
| Inline math         | `$E=mc^2$`                           | `<math>`                              |
| Display math        | `$$`…`$$` on own lines               | `<math display="block">`              |
| Front matter (YAML) | `---` fence at document start        | `<frontmatter>` holding `<entry key="…">` / `<item>` marks |
| Namespaced tags     | `<ns:tag attr="val">`                | `Mark(name="ns:tag", isTagged=true)`  |
| DOCTYPE declaration | `<!DOCTYPE html>` (case-insensitive) | `Mark(name="doctype", isTagged=true)` |

**Namespaced tags** let you embed arbitrary custom markup in a Markdown document.
Any `<namespace:tagname …>` / `</namespace:tagname>` pair passes through as `Mark`/`Unmark` events with `isTagged = true` and parsed attributes — your renderer handles them however it wants.
This covers use cases like custom card components, alert boxes, or any domain-specific block type without requiring new parser syntax.

### GFM features not supported

| Feature                                                         | Reason                                                                                     |
|-----------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| Setext headings (`===` / `---` underline)                       | Requires one-line look-ahead to distinguish from paragraph + thematic break                |
| Forward reference links (`[text][label]` before `[label]: url`) | Definition must precede usage — the append-only stream cannot revisit emitted events       |
| Tight vs. loose lists                                           | Tight/loose can only be decided after the full list closes                                 |
| Mid-paragraph tables                                            | Tables only start at a fresh block boundary                                                |
| Multi-line inline constructs                                    | `flushInline` force-closes inline state (code/em/strong/etc.) at every line/block boundary |
| Image inside link (`[![alt](src)](url)`)                        | Nested inline constructs require speculative recursive parsing                             |
| Nested inline links (`[foo [bar](/u)](/u)`)                     | Inner link is treated as label content; spec requires parser unwinding                     |
| Multi-line link parsing                                         | Link destination, title, or label spanning newlines is not supported                       |

See [markanywhere-parse/README.md](markanywhere-parse/README.md) for a full list of divergences and their rationale.

## Modules

| Module                   | Purpose                                                             |
|--------------------------|---------------------------------------------------------------------|
| `markanywhere-api`       | `SemanticEvent` sealed type — the only interface between modules    |
| `markanywhere-parse`     | Streaming parser: `Flow<String>` → `Flow<SemanticEvent>`            |
| `markanywhere-html-spec` | Facts of the HTML standard shared by the parser, the renderers and the HTML pipeline: HTML whitespace (`isHtmlWhitespace`, `isHtmlBlank`), void and raw text elements, and `Mark.classList` |
| `markanywhere-yaml`      | Streaming YAML codec: `Flow<String>.parseYaml()` → `entry` / `item` events, and `renderYaml()` back — the front matter body, usable on its own |
| `markanywhere-render`    | HTML renderer: `Flow<SemanticEvent>` → HTML string                  |
| [`markanywhere-compose`](markanywhere-compose/README.md) | Compose Multiplatform (Material 3) renderer: `Flow<SemanticEvent>` → UI, recomposing only the growing end of a streamed document |
| `markanywhere-transform` | DSL for rewriting event streams on the fly                          |
| `markanywhere-flow`      | Utilities for composing and splitting event flows                   |
| `markanywhere-extract`   | Utilities for extracting structured data from event streams         |
| `markanywhere-js`        | Kotlin/JS DOM renderer                                              |
| `markanywhere-dump`      | Injectable browser bundle exposing `window.markanywhere.dump()` — captures a live page's DOM as `SemanticEventDump` JSON |
| `markanywhere-browse`    | Drives real Chrome over CDP (via `kdriver`) to capture a live page as a `SemanticEventDump` and act on it by element reference |
| `markanywhere-html`      | HTML→Markdown pipeline `transformHtmlToMarkdown` (`resolveIcons`, `simplifyHtml`, `dropBlankInlineFormatting`, whitespace normalization, `encodeActionableRefs`), plus `applyAccessibility`, `wrapInHtmlDocument`, `wrapInSections` (rank-nested sectioning with an optional table-of-contents `nav`), and `ensureFrontmatterTitle` (derives a missing front matter `title` from the first `h1`) |
| [`markanywhere-xml`](markanywhere-xml/README.md) | `XmlParser` — XML source → `Flow<SemanticEvent>`: a multiplatform contract plus a shared conformance suite every engine must pass. `MarkanywhereXmlParser` is the multiplatform streaming engine; the JVM-only StAX binding is a reference implementation that pins the contract |
| `markanywhere-test`      | Test helpers: `sameAs` for asserting `Flow<SemanticEvent>` equality |

You can depend only on `markanywhere-parse` and consume the `Flow<SemanticEvent>` with your own renderer — the API surface is a single three-variant sealed class.
The `markanywhere-transform` module additionally lets you intercept and rewrite events before they reach any renderer.

## Elaborate rationale

We use language to convey meaning, and we use text to express language.
The document-whether scroll, codex, or book-established a paradigm for how text is preserved as a packaged unit.
Documents also introduced formatting: visual and structural conventions that signal the intent behind particular fragments of text within a larger context.

When we built machines to process text, we formalized this into "document formats".
These formats naturally inherited the hierarchical structure of books-parts, chapters, sections, paragraphs-and the software we built assumed that documents exist as complete artifacts to be parsed, transformed, and rendered.

But something new has emerged.
We started texting each other, and text became a stream of information: received, comprehended, and often discarded in the moment of reception.
This is also the communication paradigm between humans and LLMs.
The text is not a document to be opened and read-it is an unfolding stream, with alternating modalities, comprehended while being generated.

Structured documents are not the right abstraction here.
What we need instead is an ontology of expressive meaning as a stream of events: each event signaling either an incremental fragment of text or a transition between modalities of linguistic expression (from prose to code, from paragraph to heading, from plain text to emphasis).
markanywhere inverts the traditional document processing flow.
Rather than consuming complete documents and producing structure, it consumes streaming tokens and emits semantic events in real-time.
These events can then be transformed-also as a stream-into various output formats: HTML, Markdown, XML, or whatever the receiving context requires.

## The ontology of a meaningful stream of text

The `SemanticEvent` can be a:

- `Text`: a chunk of characters
- `Mark` (e.g. `<em>` tag, with optional attributes)
- `Unmark` (e.g. `</div>`, indicating that previously opened mark is closed)

`Mark` and `Unmark` carry an `isTagged` flag distinguishing the origin of the event: `true` when it comes from an actual HTML/XML tag in the source, `false` when it is derived from Markdown syntax (e.g. `*text*` yields an `em` mark with `isTagged = false`, while `<em>text</em>` yields `isTagged = true`).
The same `SemanticEvent` stream can therefore represent pure Markdown, pure HTML/XML (everything `isTagged = true`), or HTML embedded in Markdown — with the distinction preserved end-to-end so downstream renderers can treat each origin appropriately.

See the [SemanticEvent](markanywhere-api/src/commonMain/kotlin/SemanticEvents.kt) definition.

## Usage

In `build.gradle.kts` add:

```kotlin
dependencies {
    implementation("com.xemantic.markanywhere:markanywhere:0.1.3")
}
```

## Development

See [DEVELOPMENT.md](DEVELOPMENT.md) for the build layout
(the `devBuild` target-set flag and the DOM-dump fixtures with their developer tasks),
the documentation conventions,
and the maintenance notes on updating the gradle wrapper, the project dependencies, and the public API dumps.
