# markanywhere-compose

Renders a stream of semantic events as Compose Multiplatform UI with Material 3:
paragraphs and headings as `AnnotatedString`s with clickable links,
lists, task lists, tables, code blocks, block quotes and front matter as their own layouts.

It is built for text that streams in, like an LLM's answer.
The parser emits events append-only, so a block before the last one never changes again:
the module keeps such a block as the very same object in every later snapshot,
and Compose skips it.
Only the growing end of the document recomposes, at most once per frame,
however long the document gets.

## Quick start

```kotlin
@Composable
fun Answer(tokens: Flow<String>) {
    val events = remember(tokens) { tokens.parse() }
    Markanywhere(events)
}
```

`Markanywhere(events)` collects the flow while it is in the composition and renders the document as it grows.
Pass the same flow instance across recompositions (`remember` it):
a flow created anew on every recomposition restarts the stream each time.
Apply `flowOn` to produce the events off the main thread.

> Backed by [`MarkanywhereUiTest`](src/jvmTest/kotlin/MarkanywhereUiTest.kt) — `should render the README example`.

A complete document renders the same way: `Markanywhere(document)`,
where `document` comes from `flow.toMarkanywhereDocument()`.

## Long documents and chats

`Markanywhere` lays the blocks out in a `Column`, which composes all of them —
fine for a chat message, wasteful for a long document.
Add the blocks to a `LazyColumn` instead, so only the visible ones are composed,
and keep the end in view while it streams in:

```kotlin
val state = rememberMarkanywhereState(events)
val listState = rememberLazyListState()
FollowListEnd(listState, state.document)
ProvideMarkanywhere {
    LazyColumn(state = listState) {
        messages.forEach { message ->
            markanywhere(message.document, key = message.id)
        }
        markanywhere(state.document, key = "streaming")
    }
}
```

Every block has an id that stays the same while it grows, so the items keep their keys.
`FollowListEnd` stops following when the user scrolls back and resumes once they reach the end again.

## Customization

- **Style** — `MarkanywhereStyle`, by default derived from the current `MaterialTheme` by `MarkanywhereDefaults.style()`; adjust it with `copy`.
- **Components** — `MarkanywhereComponents` holds one composable per kind of block, each replaceable;
  a replacement can delegate to the default (`MarkanywhereCodeBlock`, …) and render nested blocks with `MarkanywhereBlocks`.
- **Images** — the module loads no images: the default `image` component shows the alt text.
  Plug a loader in: `MarkanywhereComponents.Default.copy(image = { image, modifier -> AsyncImage(image.src, image.alt, modifier) })`.
  An image alone in its paragraph is laid out as a block, one within text as a placeholder of `inlineImageSize`.
- **Code highlighting** — a `CodeHighlighter` returns the code as an `AnnotatedString`.
  While a code block streams in, it shows the last highlighted version with the rest plain, so highlighting never flashes back to plain text.
- **HTML elements** — an element with no Markdown equivalent (`<div>`, `<details>`, custom markup like `<x:think>`) becomes an `HtmlBlock` with its content as nested blocks;
  the default renders just the content, a replacement `html` component can render it by its `name`.
- **Links** — `onLinkClick` receives the destination of a clicked link; by default the platform's `UriHandler` opens it.
- **Selection** — the text of all blocks can be selected together (`selectable = true`, the default).
  `SelectionContainer` cannot span a lazy list, so the `markanywhere` items are not selectable together.

## The document model

`MarkanywhereDocumentBuilder` turns events into immutable `MarkanywhereDocument` snapshots one event at a time,
and can be used without any UI, e.g. to pace updates yourself or to render the model with something else.
A snapshot holds `Block`s — `Paragraph`, `Heading`, `CodeBlock`, `MathBlock`, `BlockQuote`, `ListBlock`, `Table`, `ThematicBreak`, `FrontMatter`, `HtmlBlock` —
whose inline content is the text with `InlineSpan`s over it.

HTML phrasing elements map to the same inline styles as their Markdown counterparts (`<b>` is strong, `<kbd>` is code, …),
whitespace is collapsed as in HTML (except within code),
and the content of `<script>`, `<style>`, `<head>` and `<svg>` is dropped.

## Limitations

- Math is shown as its TeX source; no math is rendered.
- A table cell holds inline content only: block elements in an HTML table cell become line breaks.
- An image alone in a paragraph is laid out as a block and loses a link around it.

## Targets

The desktop JVM, js, wasmJs, iosArm64 and iosSimulatorArm64 —
what Compose Multiplatform publishes its UI for.
There is no `macosArm64` target: the Compose Gradle plugin rejects native macOS as experimental, and macOS apps use the desktop JVM target.
