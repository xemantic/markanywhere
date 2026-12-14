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

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.sameAs
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.dump.AccessibilityAnnotations
import com.xemantic.markanywhere.flow.SemanticEventScope
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.parse.parse
import com.xemantic.markanywhere.render.renderMarkdown
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.intellij.lang.annotations.Language
import kotlin.test.Test

/**
 * Round-trip fixpoint guards for emphasis whose closing delimiter sits at the
 * very end of a link label, and for emphasis whose content carries a literal
 * delimiter. Both used to make the delimiter run *grow by one every round-trip*
 * — the unbounded `…)*` → `…)**` → `…)***` instability surfaced by the Brave
 * SERP dump, whose unsupported image-in-link puts a `*` from the image URL next
 * to a trailing `*` inside the link label.
 *
 * Two independent fixes are exercised:
 *  - parser: [com.xemantic.markanywhere.parse] closes the matching label-local
 *    emphasis frame with a closing delimiter run at the label's end instead of
 *    flushing it as literal content (see `closeLabelLocalEmphasisRun`);
 *  - renderer: [com.xemantic.markanywhere.render] backslash-escapes a literal
 *    delimiter inside an emphasis span so it does not re-pair with the span's
 *    own closing run.
 */
class EmphasisDelimiterRoundTripTest {

    // A Markdown string that is already canonical must be a stable fixpoint: a
    // parse + re-render reproduces it, and a second pass changes nothing.
    private suspend fun assertMarkdownFixpoint(
        @Language("markdown") markdown: String
    ) {
        // when
        val once = flowOf(markdown).parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()

        // then
        once sameAs markdown
        twice sameAs once
    }

    @Test
    fun `should round-trip strong spanning a whole link label`() = runTest {
        // given
        val markdown = "[**bold**](u)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip emphasis spanning a whole link label`() = runTest {
        // given
        val markdown = "[*em*](u)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip mark spanning a whole link label`() = runTest {
        // `mark` (`==`) is a span whose closer resolves on the next
        // char — but at a label's end the `]` is not that char, so the closing `==`
        // leaked into the committed link as literal content (`<mark>mark</mark>==`)
        // and grew on every round-trip. flushInlineLabelClose must consume it.
        // given
        val markdown = "[==mark==](u)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip del spanning a whole link label`() = runTest {
        // given
        val markdown = "[~~del~~](u)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip superscript spanning a whole link label`() = runTest {
        // `sup` (`^`) resolves eagerly (no buffering), so its closer is consumed
        // mid-label and never leaks — locking that this stays a fixpoint.
        // given
        val markdown = "[^sup^](u)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should reach a stable fixpoint for mixed asterisk and underscore emphasis in a link label`() = runTest {
        // The `*b*` inside a label-local `_`-em neither opens a second em nor
        // closes the `_` one — `*` and `_` never pair (CommonMark §6.2) — so both
        // `*` stay literal label content and the trailing `_` closes the em. Those
        // literal `*` do NOT grow on round-trip: the renderer's escapeInlineText
        // backslash-escapes them (they sit inside a label-local span), so re-parse
        // keeps them literal. This pins that two-sided defense (parser typing +
        // renderer escape) against the PR #57 review's "grows by one every
        // round-trip" concern.
        // when
        val once = flowOf("[_a *b* c_](u)").parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "[*a \\*b\\* c*](u)"
        twice sameAs once
    }

    @Test
    fun `should round-trip emphasis nested in a link label with a literal asterisk`() = runTest {
        // HTML-pipeline shape: an `<em>` *inside* a link label whose content holds a
        // literal `*`. The renderer must escape the inner `*` (`[*a\*b*](u)`) even
        // though it's label content — the parser's label-scoped close only resolves
        // a delimiter at the label's end, not in the middle. Unescaped, `[*a*b*](u)`
        // re-parses to the broken `<a><em>a</em>b*</a>`.
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "em" { +"a*b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[*a\\*b*](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong nested in a link label with a literal asterisk`() = runTest {
        // Without escaping this grew unboundedly: `[**a*b**](u)` → `[**a*b****](u)`.
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "strong" { +"a*b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[**a\\*b**](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong with a tagged child in a link label containing a literal asterisk`() = runTest {
        // A raw inline tag (`<b>`) between the `<strong>` and its text pushes a
        // TaggedInline frame; the label-scoped escaping must scan *past* it to the
        // strong below, else the `*` inside `<b>` is unescaped and re-pairs with the
        // strong on re-parse (`[**<b>a*b</b>**]` → `[**<b>a*b*</b>**]`, growing).
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "strong" { tag("b") { +"a*b" } } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[**<b>a\\*b</b>**](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del nested in a link label with a literal tilde`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "del" { +"a~b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[~~a\\~b~~](u)"
        assertMarkdownFixpoint(markdown)
    }

    // NOTE: the pure-renderer guard "should not escape label content against
    // emphasis opened outside the label" (render-only, no fixpoint) lives in
    // markanywhere-render's MarkdownRenderingTest — it exercises only the renderer.

    @Test
    fun `should round-trip del wrapping a link whose label text contains a tilde`() = runTest {
        // The renderer escapes label text against an outer del/mark/sup too. The
        // parser no longer lets such a delimiter close the outer span (issue #58),
        // so this is defense in depth that keeps the output unambiguous.
        // when
        val markdown = semanticEvents {
            "p" { "del" { "a"("href" to "u") { +"foo~bar" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "~~[foo\\~bar](u)~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip mark wrapping a link whose label text contains an equals pair`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "mark" { "a"("href" to "u") { +"foo==bar" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "==[foo\\=\\=bar](u)=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip superscript wrapping a link whose label text contains a caret`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "sup" { "a"("href" to "u") { +"foo^bar" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "^[foo\\^bar](u)^"
        assertMarkdownFixpoint(markdown)
    }

    // Issue #58: hand-written Markdown whose link label holds a delimiter matching
    // an emphasis span opened before the `[` used to parse into a crossed stream
    // that crashed the renderer. The parser keeps the label delimiter literal.

    @Test
    fun `should round-trip emphasis wrapping a link whose label text contains an asterisk`() = runTest {
        // given
        val markdown = "*x [a*b](u) y*"
        // when
        val once = flowOf(markdown).parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs markdown
        twice sameAs once
    }

    @Test
    fun `should render del wrapping a link whose label text contains an unescaped tilde`() = runTest {
        // when
        val once = flowOf("~~[foo~bar](u)~~").parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "~~[foo\\~bar](u)~~"
        twice sameAs once
    }

    @Test
    fun `should render mark wrapping a link whose label text contains an unescaped equals pair`() = runTest {
        // when
        val once = flowOf("==[foo==bar](u)==").parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "==[foo\\=\\=bar](u)=="
        twice sameAs once
    }

    @Test
    fun `should render superscript wrapping a link whose label text contains an unescaped caret`() = runTest {
        // when
        val once = flowOf("^[foo^bar](u)^").parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "^[foo\\^bar](u)^"
        twice sameAs once
    }

    // Issues #60 and #62: a span opened inside a del/mark/sup closes before it,
    // so the renderer writes each closing delimiter for the span it belongs to.

    @Test
    fun `should render a sup left open inside a del`() = runTest {
        // when
        val once = flowOf("~~foo ^bar~~").parse().renderMarkdown()
        // then
        once sameAs "~~foo ^bar^~~"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should render an em left open inside a del`() = runTest {
        // when
        val once = flowOf("~~a *b~~").parse().renderMarkdown()
        // then
        once sameAs "~~a *b*~~"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip a mark closed right before the closer of its del`() = runTest {
        // when
        val once = flowOf("~~a ==b~~ c").parse().renderMarkdown()
        // then
        once sameAs "~~a ==b==~~ c"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip a strong wrapping a del in a link label`() = runTest {
        // when
        val once = flowOf("[**a ~~b**](u)").parse().renderMarkdown()
        // then
        once sameAs "[**a ~~b~~**](u)"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip carets in a link label inside a sup`() = runTest {
        // when
        val once = flowOf("^a [b^ c^](u)^").parse().renderMarkdown()
        // then
        once sameAs "^a [b\\^ c\\^](u)^"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip tilde pairs in a link label inside a del`() = runTest {
        // when
        val once = flowOf("~~a [~~b~~ c](u)~~").parse().renderMarkdown()
        // then
        once sameAs "~~a [\\~\\~b\\~\\~ c](u)~~"
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip a tilde before an escaped bracket in a link label`() = runTest {
        // when
        val once = flowOf("[a~\\]b](u)").parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        twice sameAs once
    }

    @Test
    fun `should render an em left open inside a mark`() = runTest {
        // when
        val once = flowOf("==a*b").parse().renderMarkdown()
        // then
        once sameAs "==a*b*=="
        assertMarkdownFixpoint(once)
    }

    @Test
    fun `should round-trip an image-in-link label with a trailing asterisk`() = runTest {
        // The minimised Brave shape: a link label holding image-as-text whose URL
        // carries a `*`, plus a trailing `*`. The opening `*` (in the URL) and the
        // trailing `*` form a label-local emphasis that must close on the trailing
        // delimiter rather than swallow it as content (which grew the run forever).
        // given
        val markdown = "[![alt](http://x/v3/*app/a.svg)*](http://r/)"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal asterisk`() = runTest {
        // An HTML-sourced `<em>a*b</em>` — the parser never produces this shape on
        // its own, but the DOM pipeline does. The renderer must escape the inner
        // `*` so the re-emitted `*a*b*` does not re-pair into `<em>a</em>b*`.
        // when
        val markdown = semanticEvents { "p" { "em" { +"a*b" } } }.renderMarkdown()
        // then
        markdown sameAs "*a\\*b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal underscore`() = runTest {
        // `_` is NOT in delimiterBit (the renderer always emits `*` for em/strong),
        // and a `_` in `*…*` content can't close the em (CommonMark flanking: a
        // `_` adjacent to a letter is intraword-suppressed) — so it needs no escape
        // and stays a stable fixpoint. Confirms the "renderer always uses `*`" claim.
        // when
        val markdown = semanticEvents { "p" { "em" { +"foo_bar" } } }.renderMarkdown()
        // then
        markdown sameAs "*foo_bar*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal backtick`() = runTest {
        // A literal backtick inside `<em>` would eagerly open an inline code span on
        // re-parse — and `flushInline` closes `code` before `em` (LIFO), turning
        // `*a`b*` into `<em>a<code>b</code></em>` and growing every round-trip. The
        // renderer must escape the backtick like an emphasis delimiter.
        // when
        val markdown = semanticEvents { "p" { "em" { +"a`b" } } }.renderMarkdown()
        // then
        markdown sameAs "*a\\`b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong whose content contains a literal asterisk`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "strong" { +"a*b" } } }.renderMarkdown()
        // then
        markdown sameAs "**a\\*b**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip superscript whose content contains a literal caret`() = runTest {
        // `^` closes a sup span, so a literal `^` inside the span must be escaped —
        // otherwise the re-emitted `^a^b^` would re-pair into `<sup>a</sup>b^`.
        // when
        val markdown = semanticEvents { "p" { "sup" { +"a^b" } } }.renderMarkdown()
        // then
        markdown sameAs "^a\\^b^"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal tilde`() = runTest {
        // A single `~` is a valid GFM strikethrough delimiter (`~a~` is
        // `<del>a</del>`), so a lone `~` inside a `~~…~~` span must be escaped —
        // unescaped, `~~a~b~~` re-parses to the broken `<del>a</del>b<del></del>`.
        // when
        val markdown = semanticEvents { "p" { "del" { +"a~b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\~b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal tilde pair`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "del" { +"a~~b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\~\\~b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a plain mark span`() = runTest {
        // A `==…==` span whose closer ends the block used to leak the closing `==`
        // into the content (`<mark>a==</mark>`), growing the run every round-trip —
        // see the parser-side flushInline fix.
        // when
        val markdown = semanticEvents { "p" { "mark" { +"highlighted" } } }.renderMarkdown()
        // then
        markdown sameAs "==highlighted=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should conservatively escape a lone equals inside a mark span`() = runTest {
        // A lone `=` is not itself a delimiter, but escaping it anyway is the safe
        // choice: pair-only escaping can't survive the round-trip, because
        // re-parsing an escaped span splits its `\=\=` into two single-`=` text
        // events, hiding the pair from the per-event escaping pass. Over-escaping
        // (a harmless `\=`) keeps the fixpoint stable.
        // when
        val markdown = semanticEvents { "p" { "mark" { +"a=b" } } }.renderMarkdown()
        // then
        markdown sameAs "==a\\=b=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should escape an equals pair inside a mark span`() = runTest {
        // A literal `==` inside the span WOULD close mark early on re-parse.
        // when
        val markdown = semanticEvents { "p" { "mark" { +"a==b" } } }.renderMarkdown()
        // then
        markdown sameAs "==a\\=\\=b=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip an unmatched trailing mark run as literal`() = runTest {
        // `foo==` (Python equality, math) has no span to close — it must stay
        // literal, not become an empty `<mark></mark>` that renders `foo====`.
        // given
        val markdown = "foo=="
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip an unmatched trailing del run as literal`() = runTest {
        // given
        val markdown = "foo~~"
        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()
        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip strong whose content contains a literal backtick`() = runTest {
        // The backtick escape fires for ANY active emphasis (mask != 0), not just
        // `em` — locking the non-em delimiters share the same code path.
        // when
        val markdown = semanticEvents { "p" { "strong" { +"a`b" } } }.renderMarkdown()
        // then
        markdown sameAs "**a\\`b**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal backtick`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "del" { +"a`b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\`b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should NOT escape delimiters inside a fenced code block`() = runTest {
        // Escaping is suppressed inside verbatim `pre`/`code` (inPreCode) — a
        // backslash there is literal text, not an escape, so a `*`/`~`/backtick in
        // code content must pass through unchanged (escaping it would corrupt code).
        // when
        val markdown = semanticEvents { "pre" { "code" { +"a * b ~ c `d`" } } }.renderMarkdown()
        // then
        markdown sameAs "```\na * b ~ c `d`\n```"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should escape emphasis text but keep an inline code span verbatim`() = runTest {
        // An inline `<code>` inside `<em>` pushes a Code frame, so the inline-code
        // content (`x*y`) hits the `inInlineCode()` early-return (firstOpaqueFrame
        // is Code) and is NOT escaped, while the em's own text (`a*`, `b*`) IS.
        // when
        val markdown = semanticEvents {
            "p" { "em" { +"a*"; "code" { +"x*y" }; +"b*" } }
        }.renderMarkdown()
        // then
        markdown sameAs "*a\\*`x*y`b\\**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep inline code verbatim inside a del span`() = runTest {
        // Inline-code content is captured into a label buffer and reaches
        // escapeInlineText *before* its inLabel() guard, so a `~` in the
        // code content must NOT be escaped against the surrounding del — code is
        // verbatim (the `is Code` early-return). The em version above passes even
        // without the fix because `*` is excluded from the outer-delimiter bits;
        // del/mark/sup are not, which is why this case needs its own guard.
        // when
        val markdown = semanticEvents { "p" { "del" { "code" { +"a~b" } } } }.renderMarkdown()
        // then
        markdown sameAs "~~`a~b`~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep inline code verbatim inside a superscript span`() = runTest {
        // The `^` counterpart — before the fix this was not even a fixpoint
        // (`^`a\^b`^` re-parsed differently each pass).
        // when
        val markdown = semanticEvents { "p" { "sup" { "code" { +"a^b" } } } }.renderMarkdown()
        // then
        markdown sameAs "^`a^b`^"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep inline code verbatim inside a del span even with a tagged child`() = runTest {
        // A raw inline tag (`<b>`) inside the `<code>` pushes a TaggedInline frame
        // *above* the Code frame, so a top-of-stack `is Code` check would miss it
        // and the `~` would be escaped against the outer del, corrupting the code.
        // `inInlineCode()` scans past the transparent TaggedInline to the Code below.
        // when
        val markdown = semanticEvents {
            "p" { "del" { "code" { tag("b") { +"a~b" } } } }
        }.renderMarkdown()
        // then
        markdown sameAs "~~`<b>a~b</b>`~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep escaping text after a nested strong closes inside an em`() = runTest {
        // REGRESSION GUARD for refreshActiveDelimiters' full recompute: `em` and
        // `strong` BOTH map to the `*` bit, so the text after the inner strong
        // closes (`c*d`) must still be escaped against the still-open em. An
        // incremental `mask and bit.inv()` on close would clear the `*` bit on the
        // strong close and leave `c*d` unescaped — breaking this. (Leading `x`
        // breaks the `***` collapse so this isolates the recompute, not the
        // em-vs-strong nesting ambiguity.)
        // when
        val markdown = semanticEvents {
            "p" { "em" { +"x"; "strong" { +"a*b" }; +"c*d" } }
        }.renderMarkdown()
        // then
        markdown sameAs "*x**a\\*b**c\\*d*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should escape an em label content against an outer del wrapping the link`() = runTest {
        // An `em` opens inside a link label that is itself inside a `del`, so when
        // the em opens the stack is [.., Inline(del), Link, Inline(em)]. The em's
        // `~` is a cross-type delimiter inside a label-local span, so the
        // label-internal mask (firstOpaqueFrame is `Inline` → all four delimiter
        // bits) escapes it. The OUTER del below the Link is also covered, via the
        // `activeDelimiterMask and delMarkSupDelimiters` term —
        // refreshActiveDelimiters scans the WHOLE stack, so it still sees the del
        // beneath the Link + em (locked separately by the del-wrapping-a-link test).
        // when
        val markdown = semanticEvents {
            "p" { "del" { "a"("href" to "u") { "em" { +"a~b" } } } }
        }.renderMarkdown()
        // then
        markdown sameAs "~~[*a\\~b*](u)~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep inline code verbatim inside a mark span`() = runTest {
        // The `=` counterpart of the del/sup inline-code cases.
        // when
        val markdown = semanticEvents { "p" { "mark" { "code" { +"a=b" } } } }.renderMarkdown()
        // then
        markdown sameAs "==`a=b`=="
        assertMarkdownFixpoint(markdown)
    }

    // --- Cross-type delimiter escaping ----------------------------------------
    //
    // A literal delimiter of a DIFFERENT type than the open span (`~` inside
    // `<mark>`, `*` inside `<del>`, …) must also be escaped: an unescaped
    // cross-type delimiter opens a new span on re-parse, which the enclosing
    // closer then force-closes, restructuring the content every round-trip.
    // Escaping the open span's OWN delimiter (covered above) is not enough —
    // every delimiter type must be escaped whenever any span is open.

    @Test
    fun `should round-trip mark whose content contains a literal tilde`() = runTest {
        // The reviewer's headline gap: `~` (a valid lone del opener) inside `<mark>`.
        // when
        val markdown = semanticEvents { "p" { "mark" { +"a~b" } } }.renderMarkdown()
        // then
        markdown sameAs "==a\\~b=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip mark whose content contains a literal caret`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "mark" { +"a^b" } } }.renderMarkdown()
        // then
        markdown sameAs "==a\\^b=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip mark whose content contains a literal asterisk`() = runTest {
        // `*` inside a del/mark/sup span — the case a mask of
        // `activeDelimiterMask or delMarkSupDelimiters` (the `~`/`=`/`^` bits only)
        // would MISS, since it never sets the `*` bit when only mark/del/sup is open.
        // when
        val markdown = semanticEvents { "p" { "mark" { +"a*b" } } }.renderMarkdown()
        // then
        markdown sameAs "==a\\*b=="
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal caret`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "del" { +"a^b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\^b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal equals pair`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "del" { +"a==b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\=\\=b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del whose content contains a literal asterisk`() = runTest {
        // `*` inside del — another case the `or delMarkSupDelimiters` mask misses.
        // when
        val markdown = semanticEvents { "p" { "del" { +"a*b" } } }.renderMarkdown()
        // then
        markdown sameAs "~~a\\*b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal tilde`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "em" { +"a~b" } } }.renderMarkdown()
        // then
        markdown sameAs "*a\\~b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal equals pair`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "em" { +"a==b" } } }.renderMarkdown()
        // then
        markdown sameAs "*a\\=\\=b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis whose content contains a literal caret`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "em" { +"a^b" } } }.renderMarkdown()
        // then
        markdown sameAs "*a\\^b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip superscript whose content contains a literal asterisk`() = runTest {
        // `*` inside sup — the third del/mark/sup span the narrow mask would miss.
        // when
        val markdown = semanticEvents { "p" { "sup" { +"a*b" } } }.renderMarkdown()
        // then
        markdown sameAs "^a\\*b^"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip superscript whose content contains a literal tilde`() = runTest {
        // when
        val markdown = semanticEvents { "p" { "sup" { +"a~b" } } }.renderMarkdown()
        // then
        markdown sameAs "^a\\~b^"
        assertMarkdownFixpoint(markdown)
    }

    // --- Cross-type escaping inside a link label (label-internal span) ---------
    //
    // The same cross-type rule applies to a span opened INSIDE a link label: the
    // escaping mask for a label-local span is all four delimiter types, not just
    // the span's own char (the firstOpaqueFrame `is Inline` branch).

    @Test
    fun `should round-trip emphasis in a link label whose content contains a literal tilde`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "em" { +"a~b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[*a\\~b*](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip mark in a link label whose content contains a literal asterisk`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "mark" { +"a*b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[==a\\*b==](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip del in a link label whose content contains a literal caret`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { "del" { +"a^b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "[~~a\\^b~~](u)"
        assertMarkdownFixpoint(markdown)
    }

    // --- Backtick in link-label text ------------------------------------------
    //
    // A bare backtick in link-label text speculatively opens an inline code span
    // on re-parse that consumes the `]`/`(url)`, so the link never re-forms. It
    // must be escaped whenever the text is inside a label (independent of the
    // emphasis mask) — del/mark/sup wrapping a link already escaped it because
    // their `~`/`=`/`^` bit is in the mask, but em/strong wrapping (the `*` bit is
    // watermark-excluded → mask 0) and a plain link (no enclosing span → mask 0)
    // both left it bare and diverged.

    @Test
    fun `should round-trip a backtick in a plain link label`() = runTest {
        // No enclosing span at all — mask is 0, but the backtick is still a hazard.
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { +"a`b" } }
        }.renderMarkdown()
        // then
        markdown sameAs "[a\\`b](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a backtick run in a plain link label`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "a"("href" to "u") { +"a``b" } }
        }.renderMarkdown()
        // then
        markdown sameAs "[a\\`\\`b](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a backtick in a link label wrapped by emphasis`() = runTest {
        // The review's headline case: an outer `<em>` wraps the link, so the label
        // mask is 0 (the `*` bit is watermark-excluded) and the backtick was bare.
        // when
        val markdown = semanticEvents {
            "p" { "em" { "a"("href" to "u") { +"a`b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "*[a\\`b](u)*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a backtick in a link label wrapped by strong`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "strong" { "a"("href" to "u") { +"a`b" } } }
        }.renderMarkdown()
        // then
        markdown sameAs "**[a\\`b](u)**"
        assertMarkdownFixpoint(markdown)
    }

    // --- HTML <b>/<i>/<s> simplified to native emphasis (issue #92) ---------

    private suspend fun htmlToMarkdown(
        block: suspend SemanticEventScope.() -> Unit
    ): String = semanticEvents(tagged = true) { "body" { block() } }
        .transformHtmlToMarkdown()
        .renderMarkdown()

    @Test
    fun `should round-trip a b element whose content contains a literal asterisk`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"a*b" } } }
        // then
        markdown sameAs "**a\\*b**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip an i element whose content contains a literal asterisk`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "i" { +"a*b" } } }
        // then
        markdown sameAs "*a\\*b*"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip an s element whose content contains a literal tilde`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "s" { +"a~b" } } }
        // then
        markdown sameAs "~~a\\~b~~"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a strong nested in a b element`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { "strong" { +"x" } } } }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip adjacent b elements`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"a" }; "b" { +"b" } } }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip an i element nested in an em`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "em" { +"a "; "i" { +"b" }; +" c" } } }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element in the middle of a word`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"foo"; "b" { +"bar" }; +"baz" } }
        // then
        markdown sameAs "foo**bar**baz"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element ending in punctuation before a digit`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Price:" }; +"5" } }
        // then
        markdown sameAs "**Price:**&#53;"
        assertMarkdownFixpoint(markdown)
    }

    // --- non-ASCII punctuation around a delimiter (issue #93) ----------------
    // The parser's flanking rule counts only ASCII punctuation (a deliberate
    // GFM divergence, issue #164), so the renderer must classify the chars
    // around a delimiter the same way: non-ASCII punctuation reads as a word
    // char on both sides.

    @Test
    fun `should round-trip a b element ending in punctuation before a euro sign`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Price:" }; +"€5" } }
        // then
        markdown sameAs "**Price:**&#8364;5"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element ending in punctuation before a curly quote`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Note:" }; +"“x”" } }
        // then
        markdown sameAs "**Note:**&#8220;x”"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element ending in a curly quote before a word char`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"“x”" }; +"y" } }
        // then
        markdown sameAs "**“x”**y"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element opening on a curly quote after a word char`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"x"; "b" { +"“y”" } } }
        // then
        markdown sameAs "x**“y”**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element opening on ASCII punctuation after a word char`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"x"; "b" { +":y" }; +"z" } }
        // then
        markdown sameAs "x<strong>:y</strong>z"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong opening on inline code after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "code" { +"c" } }; +"z" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<strong>`c`</strong>z"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong opening on a link after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "a"("href" to "u") { +"l" } }; +"z" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<strong>[l](u)</strong>z"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong opening on em whose text starts with punctuation after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "em" { +":y" } }; +"z" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<strong>*:y*</strong>z"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep a delimiter run for strong opening on em after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "em" { +"y" } }; +" z" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x***y*** z"
        assertMarkdownFixpoint(markdown)
    }

    // The emphasis is lost on re-parse, as on base: the parser closes inline
    // state at the line end (see CLAUDE.md "Inline state cannot span line
    // breaks"), but the source stays stable and no closing tag shows up.
    @Test
    fun `DIVERGENCE - should keep the delimiter of em opening on a hard break after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"a"; "em" { "br" {}; +"b" } } }
        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        assert("<em>" !in once)
        twice sameAs once
    }

    @Test
    fun `DIVERGENCE - should keep the delimiter of strong opening on a block after a word char`() = runTest {
        // given
        val events = semanticEvents { "p" { +"a"; "strong" { "p" { +":b" } } } }
        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        assert("<strong>" !in once)
        twice sameAs once
    }

    @Test
    fun `should open an em holding strong after a word char as a raw tag`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "em" { "strong" { +"y" }; +"z" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<em>**y**z</em>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should open an em holding only strong after a word char as a raw tag`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "em" { "strong" { +"y" } } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<em>**y**</em>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should write a hard break inside emphasis written as a raw tag as a tag`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "em" { +":a"; "br" {}; +"b" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<em>:a<br>b</em>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should reach a fixpoint for a hard break inside emphasis opening on code or a link`() = runTest {
        for (events in listOf(
            semanticEvents { "p" { +"x"; "em" { "code" { +"c" }; "br" {}; +"b" } } },
            semanticEvents { "p" { +"x"; "em" { "a"("href" to "u") { +"l" }; "br" {}; +"b" } } }
        )) {
            // when
            val once = events.renderMarkdown()
            val twice = flowOf(once).parse().renderMarkdown()
            // then
            assert("<br>" in once)
            twice sameAs once
        }
    }

    @Test
    fun `should keep emphasis written as a raw tag open across an inline button on a heading line`() = runTest {
        // given
        val events = semanticEvents {
            "h1" { +"x"; "em" { +":a"; tag("button") { +"b" }; +"c" } }
        }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "# x<em>:a<button>b</button>c</em>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep emphasis written as a raw tag open across an inline button in a table cell`() = runTest {
        // given
        val events = semanticEvents {
            "table" { "tr" { "td" { +"x"; "em" { +":a"; tag("button") { +"b" }; +"c" } } } }
        }
        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        assert("x<em>:a<button>b</button>c</em>" in once)
        twice sameAs once
    }

    // A block-level button spills the link to a raw `<a>` tag and renders as a
    // block, so the emphasis closes before it, as before any block.
    @Test
    fun `should close emphasis written as a raw tag before a button spilling its link`() = runTest {
        // given
        val events = semanticEvents {
            "p" { "a"("href" to "u") { +"x"; "em" { +":a"; tag("button") { +"b" }; +"c" } } }
        }
        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "<a href=\"u\">\n\nx<em>:a</em>\n\n<button>\n\nb\n\n</button>\n\nc\n\n</a>"
        twice sameAs once
    }

    @Test
    fun `should keep emphasis written as a raw tag open across an inline tag in a link label`() = runTest {
        // given
        val events = semanticEvents {
            "p" { "a"("href" to "u") { +"x"; "em" { +":a"; tag("kbd") { +"b" }; +"c" } } }
        }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "[x<em>:a<kbd>b</kbd>c</em>](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should nest strong in strong opening after a word char transparently`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "strong" { +"y" } }; +" z" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x**y** z"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should write a hard break inside a raw b tag as a tag`() = runTest {
        // given
        val events = semanticEvents { "p" { tag("b") { +"a"; "br" {}; +"b" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "<b>a<br>b</b>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should write a soft break inside a raw b tag as a space`() = runTest {
        // given
        val events = semanticEvents { "p" { tag("b") { +"a\nb" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "<b>a b</b>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should write a soft break inside emphasis written as a raw tag as a space`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "em" { +":a\nb" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<em>:a b</em>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `DIVERGENCE - should close emphasis written as a raw tag before a link spilled around a block`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "a"("href" to "u") { "h2" { +"t" } } } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x<strong></strong>\n\n<a href=\"u\">\n\n## t\n\n</a>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should write a soft break inside emphasis written as a raw tag in a type-7 html block as a space`() = runTest {
        // given
        val events = semanticEvents { tag("x-card") { +"\n"; "p" { +"x"; "em" { +":a\nb" } } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "<x-card>\n\nx<em>:a b</em>\n\n</x-card>"
        assertMarkdownFixpoint(markdown)
    }

    // In a list item the parser never sub-parses an HTML block, so past its
    // first blank line the block's text is still raw, and a line break inside
    // emphasis written as a raw tag stays a line break — the `inItem` half of
    // `inType7HtmlBlock`, which `textContext`'s verbatim rule currently
    // duplicates (#221). Pins the rendered shape only: its re-parse is lossy.
    @Test
    fun `should keep a soft break inside emphasis written as a raw tag in a type-7 html block in a list item`() = runTest {
        // given
        val events = semanticEvents { "ul" { "li" { tag("x-card") { +"\n"; "p" { +"x"; "em" { +":a\nb" } } } } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "- <x-card>\n\n  x<em>:a\n  b</em>\n\n  </x-card>"
    }

    @Test
    fun `should keep a raw br tag inside a raw b tag on its line`() = runTest {
        // given
        val events = semanticEvents { "p" { tag("b") { +"a"; tag("br") {}; +"b" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "<b>a<br>b</b>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep a raw img tag inside a raw b tag on its line`() = runTest {
        // given
        val events = semanticEvents { "p" { tag("b") { +"a"; tag("img", "src" to "i.png") {}; +"b" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "<b>a<img src=\"i.png\">b</b>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should close emphasis written as a raw tag before a block inside it`() = runTest {
        // given
        val events = semanticEvents { "div" { +"x"; "em" { +":a"; "p" { +"b" } } } }
        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        // then
        once sameAs "<div>x<em>:a</em>\n\nb\n</div>"
        twice sameAs once
    }

    @Test
    fun `should round-trip a b element opening on CJK punctuation after a CJK ideograph`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"中文"; "b" { +"「引用」" }; +"中文" } }
        // then
        markdown sameAs "中文**「引用」**中文"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip emphasis around Unicode punctuation on either side`() = runTest {
        for (c in listOf('“', '”', '«', '»', '—', '¿', '。')) {
            // when
            val markdown = semanticEvents {
                "p" {
                    +"a$c"
                    "strong" { +"${c}b$c" }
                    +"${c}d"
                    "em" { +"e$c" }
                    +"f"
                }
            }.renderMarkdown()
            // then
            assertMarkdownFixpoint(markdown)
        }
    }

    @Test
    fun `should round-trip a b element opening on a euro sign after a word char`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"x"; "b" { +"€5" }; +" y" } }
        // then
        markdown sameAs "x**€5** y"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element after non-ASCII punctuation`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { +"«"; "b" { +"x" }; +"»" } }
        // then
        markdown sameAs "«**x**»"
        assertMarkdownFixpoint(markdown)
    }

    // Pins the renderer's flanking classes to the parser's, which live in
    // sibling modules with no shared home: for every punctuation, symbol and
    // separator char after a closer that ends in punctuation, the rendered
    // Markdown must re-parse to the same strong span.
    @Test
    fun `should agree with the parser on every char after a closer ending in punctuation`() = runTest {
        // given
        val chars = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isFlankingCandidate() }
        val failures = mutableListOf<String>()

        // when
        for (c in chars) {
            val markdown = semanticEvents { "p" { "strong" { +"a:" }; +"${c}b" } }.renderMarkdown()
            val reparsed = flowOf(markdown).parse().renderMarkdown()
            if (reparsed != markdown) failures += "U+${c.code.toString(16)}: $markdown -> $reparsed"
        }

        // then
        assert(failures.isEmpty())
    }

    // The other axis of the same pin: every candidate as the last char inside
    // the span, before a word char, a non-ASCII punctuation char and a
    // non-ASCII whitespace char after the closer — one test each, as one pass
    // over every candidate is all a Kotlin/JS test may take within its timeout.
    @Test
    fun `should agree with the parser on every char ending the content of a span before a word char`() = runTest {
        assertContentEndAgreesWithParser(follower = "b")
    }

    @Test
    fun `should agree with the parser on every char ending the content of a span before non-ASCII punctuation`() = runTest {
        assertContentEndAgreesWithParser(follower = "€b")
    }

    @Test
    fun `should agree with the parser on every char ending the content of a span before a curly quote`() = runTest {
        assertContentEndAgreesWithParser(follower = "“b")
    }

    @Test
    fun `should agree with the parser on every char opening the content of a span after a word char`() = runTest {
        // given
        val chars = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isFlankingCandidate() }
        val failures = mutableListOf<String>()

        // when
        // An opener that does not re-parse leaves literal text that may render
        // back to the same string, so the span itself must survive too.
        for (c in chars) {
            val markdown = semanticEvents { "p" { +"a"; "strong" { +"${c}b" }; +" d" } }.renderMarkdown()
            val reparsed = flowOf(markdown).parse().toList()
            val spanKept = reparsed.any { it is SemanticEvent.Mark && it.name == "strong" }
            val rendered = reparsed.asFlow().renderMarkdown()
            if (!spanKept || rendered != markdown) failures += "U+${c.code.toString(16)}: $markdown -> $rendered"
        }

        // then
        assert(failures.isEmpty())
    }

    @Test
    fun `should agree with the parser on every char ending the content of a span before a no-break space`() = runTest {
        assertContentEndAgreesWithParser(follower = "\u00A0b")
    }

    private suspend fun assertContentEndAgreesWithParser(follower: String) {
        // given
        val chars = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isFlankingCandidate() }
        val failures = mutableListOf<String>()

        // when
        for (c in chars) {
            val markdown = semanticEvents { "p" { "strong" { +"a$c" }; +follower } }.renderMarkdown()
            val reparsed = flowOf(markdown).parse().renderMarkdown()
            if (reparsed != markdown) failures += "U+${c.code.toString(16)}: $markdown -> $reparsed"
        }

        // then
        assert(failures.isEmpty())
    }

    @Test
    fun `should round-trip a b element ending in a no-break space before a digit`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Price:\u00A0" }; +"5" } }
        // then
        markdown sameAs "**Price:**\u00A05"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a strong span ending in a no-break space at the paragraph end`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x "; "strong" { +"y\u00A0" } } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "x **y**\u00A0"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a no-break space ending a span before a soft break`() = runTest {
        assertMarkdownFixpoint("**a**\u00A0\nb")
    }

    @Test
    fun `should round-trip a no-break space between two spans`() = runTest {
        assertMarkdownFixpoint("*a*\u00A0**b**")
    }

    @Test
    fun `should round-trip a strong span ending in a tab before a word`() = runTest {
        // given
        val events = semanticEvents { "p" { "strong" { +"a:\t" }; +"b" } }
        // when
        val markdown = events.renderMarkdown()
        // then
        markdown sameAs "**a:**\tb"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element whose trailing space separates it from the next word`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Note: " }; +"text" } }
        // then
        markdown sameAs "**Note:** text"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element wrapping a list`() = runTest {
        // when
        val markdown = htmlToMarkdown { "b" { "ul" { "li" { +"x "; "b" { +"y" } } } } }
        // then
        assert("**y**" in markdown)
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element wrapping a paragraph`() = runTest {
        // when
        val markdown = htmlToMarkdown { "b" { "p" { +"x "; "b" { +"y" } } } }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element wrapping text and a list`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Lead:"; "ul" { "li" { +"x" } } } } }
        // then
        assertMarkdownFixpoint(markdown)
        assertNoLiteralTag(markdown)
    }

    @Test
    fun `should round-trip a b element wrapping a list after text`() = runTest {
        // when
        val markdown = htmlToMarkdown { "div" { +"Intro "; "b" { "ul" { "li" { +"x" } } } } }
        // then
        assertMarkdownFixpoint(markdown)
        assertNoLiteralTag(markdown)
    }

    @Test
    fun `should round-trip a b element wrapping text and a list inside a sentence`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { +"Intro "; "b" { +"Lead:"; "ul" { "li" { +"x" } } }; +" tail" }
        }
        // then
        assertMarkdownFixpoint(markdown)
        assertNoLiteralTag(markdown)
    }

    @Test
    fun `should round-trip nested emphasis elements wrapping a list`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "b" { +"a"; "i" { +"b"; "ul" { "li" { +"x" } } } } }
        }
        // then
        assertMarkdownFixpoint(markdown)
        assertNoLiteralTag(markdown)
    }

    @Test
    fun `DIVERGENCE - should not round-trip a b element wrapping a list in a list item`() = runTest {
        // An HTML block inside a list item stays raw text across a blank line
        // (the parser never sub-parses it, see HtmlBlockInListItemTest), so the
        // nested list comes back as raw text — stable from the second render.
        // when
        val markdown = htmlToMarkdown {
            "ul" { "li" { "b" { +"Lead:"; "ul" { "li" { +"x" } } } } }
        }
        val reparsed = flowOf(markdown).parse().renderMarkdown()
        // then
        markdown sameAs "\n- <b>\n\n  Lead:\n\n  - x\n\n  </b>"
        reparsed sameAs "- <b>\n  Lead:\n  - x\n  </b>"
        flowOf(reparsed).parse().renderMarkdown() sameAs reparsed
    }

    @Test
    fun `DIVERGENCE - should not round-trip a b element wrapping a list in a blockquote`() = runTest {
        // HTML block detection is suppressed inside a blockquote, so the `<b>`
        // line re-parses as an empty inline tag and `</b>` as text — re-rendered
        // escaped.
        // when
        val markdown = htmlToMarkdown {
            "blockquote" { "p" { "b" { +"Lead:"; "ul" { "li" { +"x" } } } } }
        }
        val reparsed = flowOf(markdown).parse().renderMarkdown()
        // then
        markdown sameAs ">\n> <b>\n>\n> Lead:\n>\n> - x\n>\n> </b>"
        reparsed sameAs "> <b></b>\n>\n> Lead:\n>\n> - x\n>\n> \\</b>"
        flowOf(reparsed).parse().renderMarkdown() sameAs reparsed
    }

    // The raw tag must re-parse as a balanced mark/unmark pair, never as a `<b>`
    // closed at its line end followed by an orphan `</b>` text.
    private suspend fun assertNoLiteralTag(markdown: String) {
        // when
        val texts = flowOf(markdown).parse().toList()
            .filterIsInstance<SemanticEvent.Text>().joinToString("") { it.text }
        // then
        assert("</b>" !in texts)
    }

    @Test
    fun `should round-trip a b element followed by an i element wrapping a b element`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"a" }; "i" { "b" { +"b" } } } }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element followed by a link whose label is a b element`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "b" { +"Price:" }; "a"("href" to "u") { "b" { +"5" } } }
        }
        // then
        markdown sameAs "**Price:**[**5**](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element followed by a b element holding a nested b element`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "b" { +"x" }; "b" { +"y"; "b" { +"z" } } }
        }
        // then
        markdown sameAs "**xyz**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element holding a nested b element followed by a b element`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "b" { +"x"; "b" { +"y" } }; "b" { +"z" } }
        }
        // then
        markdown sameAs "**xyz**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip adjacent b elements nested in a b element inside a link label`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "a"("href" to "u") { "b" { +"a"; "b" { +"b" }; "b" { +"c*d" } } } }
        }
        // then
        markdown sameAs "[**abc\\*d**](u)"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip strong spans abutting em spans`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "em" { +"a" }; "strong" { +"b" }; "em" { +"c" } }
        }
        // then
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip a b element followed by a space and an i element`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"Note:" }; +" "; "i" { +"see" }; +" this" } }
        // then
        markdown sameAs "**Note:** *see* this"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should round-trip b elements separated by a line break`() = runTest {
        // when
        val markdown = htmlToMarkdown { "p" { "b" { +"a" }; "br" {}; "b" { +"b" } } }
        // then
        markdown sameAs "**a**  \n**b**"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep the actionable ref of a b element`() = runTest {
        // when
        val markdown = htmlToMarkdown {
            "p" { "b"(AccessibilityAnnotations.REF to "12") { +"Expand" } }
        }
        // then
        markdown sameAs "<b ref=\"12\">Expand</b>"
        assertMarkdownFixpoint(markdown)
    }

    @Test
    fun `should keep a b element inside preformatted code as a tag`() = runTest {
        // when
        val markdown = htmlToMarkdown { "pre" { "code" { +"\$ "; "b" { +"ls" } } } }
        // then
        assert("**" !in markdown)
        assert("<b>ls</b>" in markdown)
    }
}

// A char that could decide the flanking of a delimiter it follows: Unicode
// punctuation, symbols and separators, plus the whitespace controls that stay
// inside a line. Line feed and carriage return end the paragraph instead. The
// ASCII chars that open inline syntax of their own (`$b` math, `~b` del,
// `` `b `` code, `<b` a tag, …) are included: the renderer escapes them where
// they would (issue #162).
private fun Char.isFlankingCandidate(): Boolean = when (category) {
    CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION,
    CharCategory.START_PUNCTUATION, CharCategory.END_PUNCTUATION,
    CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
    CharCategory.OTHER_PUNCTUATION, CharCategory.MATH_SYMBOL,
    CharCategory.CURRENCY_SYMBOL, CharCategory.MODIFIER_SYMBOL,
    CharCategory.OTHER_SYMBOL, CharCategory.SPACE_SEPARATOR,
    CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR -> true
    else -> this == '\t' || this == '\u000B' || this == '\u000C' || this in '\u001C'..'\u001F'
}
