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
import com.xemantic.kotlin.test.sameAsHtml
import com.xemantic.markanywhere.dump.AccessibilityAnnotations
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.render.MARKDOWN_NATIVE_MARK_NAMES
import com.xemantic.markanywhere.render.renderHtml
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class SimplifyHtmlTest {

    // --- drop ---------------------------------------------------------------

    @Test
    fun `MARKDOWN_NATIVE_TAGS must stay in sync with the renderer native mark names`() {
        // The two modules are siblings with no shared home for the set, so the
        // mirror is asserted rather than shared (see LINK_BLOCK_CONTENT_TAGS).
        // then
        assert(MARKDOWN_NATIVE_TAGS == MARKDOWN_NATIVE_MARK_NAMES)
    }

    @Test
    fun `should drop script tag and its text content entirely`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "script" { +"console.log('x')" }
                "p" { +"after" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"after" }
        }
    }

    @Test
    fun `should drop script tag even when it carries a presentation role`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "script"("role" to "none") { +"console.log('x')" }
                "p" { +"after" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"after" }
        }
    }

    @Test
    fun `should drop style tag and any nested marks inside it`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "style" {
                    "media" { +"screen" }
                    +"body { color: red; }"
                }
                "p" { +"content" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"content" }
        }
    }

    @Test
    fun `should drop link and noscript tags`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "link"("rel" to "stylesheet") { }
                "noscript" { +"no js" }
                "p" { +"content" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"content" }
        }
    }

    // --- unwrap -------------------------------------------------------------

    @Test
    fun `should unwrap div span and other presentational wrappers`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "div"("class" to "container") {
                    "span"("class" to "highlight") { +"text " }
                    "font"("color" to "red") { +"more" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — div, span, font and body all unwrapped
        output sameAs semanticEvents {
            +"text "
            +"more"
        }
    }

    // --- preserve with id only ---------------------------------------------

    @Test
    fun `should preserve nav and section with id and strip other attributes`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "nav"("id" to "main-nav", "class" to "menu", "role" to "navigation") {
                    +"navigation"
                }
                "section"("id" to "intro", "data-section" to "x") {
                    +"intro body"
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("nav", "id" to "main-nav") { +"navigation" }
            tag("section", "id" to "intro") { +"intro body" }
        }
    }

    @Test
    fun `should preserve nav and section without id when none is set`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "nav"("class" to "menu") { +"navigation" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("nav") { +"navigation" }
        }
    }

    @Test
    fun `should preserve paragraph and heading tags stripping presentational attrs`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "h1"("id" to "title", "class" to "huge") { +"Title" }
                "p"("class" to "lead", "style" to "margin:0") { +"Lead text" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h1"("id" to "title") { +"Title" }
            "p" { +"Lead text" }
        }
    }

    @Test
    fun `should preserve list structure stripping class on ul and li`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "ul"("class" to "items") {
                    "li"("class" to "item") { +"one" }
                    "li" { +"two" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "ul" {
                "li" { +"one" }
                "li" { +"two" }
            }
        }
    }

    // --- inline emphasis (no attrs) -----------------------------------------

    @Test
    fun `should preserve inline emphasis tags discarding all attributes`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "p" {
                +"hello "
                "em"("class" to "emph") { +"world" }
                +" and "
                "strong"("id" to "x") { +"bold" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                +"hello "
                "em" { +"world" }
                +" and "
                "strong" { +"bold" }
            }
        }
    }

    @Test
    fun `should render b i s and strike as Markdown strong em and del`() = runTest {
        // given
        // HTML5 gives <b>, <i> and <s> meanings of their own, but the web keeps
        // using them for plain bold / italic / strikethrough, and a Markdown
        // reader cannot act on the distinction — so they become native emphasis
        val input = semanticEvents(tagged = true) {
            "p" {
                "b"("class" to "noisy") { +"bring attention to element" }
                +" "
                "i" { +"idiomatic text element" }
                +" "
                "s" { +"strikethrough element" }
                +" "
                "strike" { +"depreciated strike" }
                +" "
                "u" { +"underline" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                "strong" { +"bring attention to element" }
                +" "
                "em" { +"idiomatic text element" }
                +" "
                "del" { +"strikethrough element" }
                +" "
                "del" { +"depreciated strike" }
                +" "
                tag("u") { +"underline" }
            }
        }
    }

    @Test
    fun `should keep emphasis wrapping block content as a tag`() = runTest {
        // given — Markdown emphasis cannot span blocks, while a raw tag can wrap them
        val input = semanticEvents(tagged = true) {
            "b" { "ul" { "li" { +"x "; "b" { +"y" } } } }
            "strong" { "p" { +"z" } }
        }

        // when
        val output = input.simplifyHtml()

        // then — the inner `b` sits inside a block, so it is emphasis again
        output sameAs semanticEvents {
            tag("b") { "ul" { "li" { +"x "; "strong" { +"y" } } } }
            tag("strong") { "p" { +"z" } }
        }
    }

    @Test
    fun `should keep emphasis carrying a kept attribute as a tag`() = runTest {
        // given — Markdown emphasis has no syntax for attributes, a raw tag does
        val input = semanticEvents(tagged = true) {
            "p" {
                "b"("data-ref" to "1") { +"a" }
                "em"("data-ref" to "2") { +"b" }
            }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf("data-ref"))

        // then
        output sameAs semanticEvents {
            "p" {
                tag("b", "data-ref" to "1") { +"a" }
                tag("em", "data-ref" to "2") { +"b" }
            }
        }
    }

    @Test
    fun `should not rename b i and s inside code`() = runTest {
        // given — inside code a delimiter would read as part of the code
        val input = semanticEvents(tagged = true) {
            "pre" { "code" { +"\$ "; "b" { +"ls" } } }
            "p" { "code" { "i" { +"x" } } }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "pre" { "code" { +"\$ "; tag("b") { +"ls" } } }
            "p" { "code" { tag("i") { +"x" } } }
        }
    }

    // --- custom attribute whitelists ---------------------------------------

    @Test
    fun `should preserve a with href and title only`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"(
                    "href" to "https://example.com",
                    "title" to "Example",
                    "class" to "external",
                    "target" to "_blank",
                ) { +"link" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                "a"("href" to "https://example.com", "title" to "Example") { +"link" }
            }
        }
    }

    @Test
    fun `should unwrap an a without href keeping its content`() = runTest {
        // given - an `<a>` with no `href` is a placeholder (HTML §4.5.1), not a
        // link: quotes.toscrape.com renders its tags this way (issue #110)
        val input = semanticEvents(tagged = true) {
            "p" {
                +"Tags: "
                "a"("class" to "tag") { +"change" }
                +" and a real "
                "a"("href" to "/x") { +"link" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                +"Tags: "
                +"change"
                +" and a real "
                "a"("href" to "/x") { +"link" }
            }
        }
    }

    @Test
    fun `should keep an a with an empty href as a link`() = runTest {
        // given - an empty `href` resolves to the current document, so it is a
        // real (if useless) link; only an absent one is a placeholder
        val input = semanticEvents(tagged = true) {
            "p" { "a"("href" to "") { +"here" } }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { "a"("href" to "") { +"here" } }
        }
    }

    @Test
    fun `should keep an a without href that carries a kept ref`() = runTest {
        // given - a scripted placeholder the capture found actionable; it must
        // stay a link for encodeActionableRefs to fold its ref into
        val input = semanticEvents(tagged = true) {
            "p" { "a"("class" to "more", AccessibilityAnnotations.REF to "5") { +"more" } }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf(AccessibilityAnnotations.REF))

        // then
        output sameAs semanticEvents {
            "p" { "a"(AccessibilityAnnotations.REF to "5") { +"more" } }
        }
    }

    @Test
    fun `should keep an a without href carrying a keep-attribute as a tag`() = runTest {
        // given - the correlation id must survive, but not as a Markdown link
        val input = semanticEvents(tagged = true) {
            "p" { "a"("class" to "tag", "golemId" to "1") { +"change" } }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf("golemId"))

        // then
        output sameAs semanticEvents {
            "p" { tag("a", "golemId" to "1") { +"change" } }
        }
    }

    @Test
    fun `should unwrap an a without href carrying an id by default`() = runTest {
        // given - a named-anchor target: kept only on request, since the
        // Markdown renderer cannot carry it (issue #138)
        val input = semanticEvents(tagged = true) {
            "h2" {
                "a"("id" to "sec2") { }
                +"Section 2"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h2" { +"Section 2" }
        }
    }

    @Test
    fun `should keep a fragment target a with its id when asked to`() = runTest {
        // given - a `#sec2` link elsewhere points at the anchor's `id` (issue #138)
        val input = semanticEvents(tagged = true) {
            "h2" {
                "a"("id" to "sec2", "class" to "anchor") { }
                +"Section 2"
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then - a tag, not a Markdown link: there is no destination
        output sameAs semanticEvents {
            "h2" {
                tag("a", "id" to "sec2") { }
                +"Section 2"
            }
        }
    }

    @Test
    fun `should keep a fragment target a with its name when asked to`() = runTest {
        // given - the legacy named anchor: fragment navigation resolves an
        // `a` element's `name` like an `id`
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("name" to "intro") { +"Introduction" }
                +" text"
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "name" to "intro") { +"Introduction" }
                +" text"
            }
        }
    }

    @Test
    fun `should unwrap an a without href whose id is blank even when keeping fragment targets`() = runTest {
        // given - a whitespace-only id names nothing a link can point at
        val input = semanticEvents(tagged = true) {
            "p" { "a"("id" to " ") { +"x" } }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" { +"x" }
        }
    }

    @Test
    fun `should unwrap a scripted a without href even when keeping fragment targets`() = runTest {
        // given - an `id` on a scripted control is a hook for code, not a
        // target (the Bing `sw_clx` shape), whichever signal gives it away
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "sw_clx", "role" to "button") { +"a" }
                "a"("id" to "b", "tabindex" to "0") { +"b" }
                "a"("id" to "c", "onclick" to "go()") { +"c" }
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" {
                +"a"
                +"b"
                +"c"
            }
        }
    }

    @Test
    fun `should keep a skip link target with a negative tabindex when keeping fragment targets`() = runTest {
        // given - `tabindex="-1"` takes the anchor out of the tab order and only
        // lets the skip link move focus to it (issue #196); an invalid tabindex
        // makes nothing focusable at all
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "main-content", "tabindex" to "-1") { }
                "a"("id" to "x", "tabindex" to "x") { }
                "a"("id" to "z", "tabindex" to " +0") { +"z" }
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then - only a tabbable anchor is a scripted control
        output sameAs semanticEvents {
            "p" {
                tag("a", "id" to "main-content") { }
                tag("a", "id" to "x") { }
                +"z"
            }
        }
    }

    @Test
    fun `should unwrap an a without href the capture found actionable even when keeping fragment targets`() = runTest {
        // given - an editing host is focusable, so the capture gave it a ref,
        // which gives the control away even when the caller did not keep the
        // ref and no role, tabindex or handler does (issue #196)
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "note", "contenteditable" to "true", AccessibilityAnnotations.REF to "12") {
                    +"Note"
                }
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" { +"Note" }
        }
    }

    @Test
    fun `should keep a captured skip link target whose ref only a negative tabindex explains`() = runTest {
        // given - Blink reports a `tabindex="-1"` element focusable, so the
        // capture gives the skip-link target a ref too (issue #196)
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "main-content", "tabindex" to "-1", AccessibilityAnnotations.REF to "3") { }
                +"Content"
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "id" to "main-content") { }
                +"Content"
            }
        }
    }

    @Test
    fun `should keep a fragment target whose role names no ARIA role`() = runTest {
        // given - a browser skips a token naming no role, so `role="bogus"` is
        // no role at all, while a recognised one is a scripted control
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "a", "role" to "bogus") { +"a" }
                "a"("id" to "b", "role" to "bogus BUTTON") { +"b" }
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "id" to "a") { +"a" }
                +"b"
            }
        }
    }

    @Test
    fun `should keep a fragment target whose on attribute is no event handler`() = runTest {
        // given - `only` and `onboarding-step` merely start with "on"; an event
        // handler is matched by name, ASCII case-insensitively
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("id" to "a", "only" to "") { +"a" }
                "a"("id" to "b", "onboarding-step" to "2") { +"b" }
                "a"("id" to "c", "OnMouseOver" to "hl()") { +"c" }
            }
        }

        // when
        val output = input.simplifyHtml(keepFragmentTargets = true)

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "id" to "a") { +"a" }
                tag("a", "id" to "b") { +"b" }
                +"c"
            }
        }
    }

    @Test
    fun `should keep the name of an a kept by another rule when keeping fragment targets`() = runTest {
        // given - the earlier branches keep an anchor for other reasons, and
        // its `name` is still a target (issue #196)
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("name" to "intro", "data-x" to "7") { +"a" }
                "a"("name" to "more", AccessibilityAnnotations.REF to "5") { +"b" }
                "a"("name" to "sec2", "href" to "/x") { +"c" }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf("data-x", AccessibilityAnnotations.REF),
            keepFragmentTargets = true,
        )

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "name" to "intro", "data-x" to "7") { +"a" }
                "a"("name" to "more", AccessibilityAnnotations.REF to "5") { +"b" }
                "a"("href" to "/x", "name" to "sec2") { +"c" }
            }
        }
    }

    @Test
    fun `should drop the name of an a kept by another rule by default`() = runTest {
        // given - the default output is unchanged by issue #196: a raw `<a>`
        // the Markdown renderer emits would carry the `name` along
        val input = semanticEvents(tagged = true) {
            "p" {
                "a"("name" to "intro", "data-x" to "7") { +"a" }
                "a"("name" to "sec2", "href" to "/x") { +"c" }
            }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf("data-x"))

        // then
        output sameAs semanticEvents {
            "p" {
                tag("a", "data-x" to "7") { +"a" }
                "a"("href" to "/x") { +"c" }
            }
        }
    }

    @Test
    fun `should keep a fragment target in the rendered HTML when asked to`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "h2" {
                    "a"("id" to "sec2") { }
                    +"Section 2"
                }
                "p" { "a"("href" to "#sec2") { +"back" } }
            }
        }

        // when
        val html = input.simplifyHtml(keepFragmentTargets = true).renderHtml()

        // then
        html sameAsHtml """
            <h2>
              <a id="sec2"></a>Section 2
            </h2>
            <p>
              <a href="#sec2">back</a>
            </p>
        """.trimIndent()
    }

    @Test
    fun `should unwrap an a without href wrapping block content`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "a"("class" to "card") { "h2" { +"Headline" } }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h2" { +"Headline" }
        }
    }

    @Test
    fun `should preserve img with src and alt and title`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "p" {
                "img"(
                    "src" to "pic.png",
                    "alt" to "a picture",
                    "width" to "200",
                    "loading" to "lazy",
                ) { }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                "img"("src" to "pic.png", "alt" to "a picture") { }
            }
        }
    }

    @Test
    fun `should preserve code class for language hint`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "pre" {
                "code"("class" to "language-kotlin", "data-line" to "1") { +"val x = 1" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin") { +"val x = 1" }
            }
        }
    }

    @Test
    fun `should preserve ol start attribute`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "ol"("start" to "5", "type" to "1") {
                "li" { +"five" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "ol"("start" to "5") {
                "li" { +"five" }
            }
        }
    }

    @Test
    fun `should preserve th and td alignment and span attrs`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "table" {
                "thead" {
                    "tr" {
                        "th"("align" to "left", "colspan" to "2", "class" to "head") {
                            +"H"
                        }
                    }
                }
                "tbody" {
                    "tr" {
                        "td"("align" to "right", "rowspan" to "2", "style" to "x") {
                            +"v"
                        }
                    }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th"("align" to "left", "colspan" to "2") { +"H" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td"("align" to "right", "rowspan" to "2") { +"v" }
                    }
                }
            }
        }
    }

    // --- form elements -----------------------------------------------------

    @Test
    fun `should preserve form input and button with semantic attributes`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "form"("action" to "/submit", "method" to "post", "class" to "f") {
                "label"("for" to "n", "class" to "lbl") { +"Name" }
                "input"(
                    "id" to "n",
                    "type" to "text",
                    "name" to "name",
                    "required" to "",
                    "class" to "input",
                ) { }
                "button"("type" to "submit", "class" to "btn") { +"Go" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("form", "action" to "/submit", "method" to "post") {
                tag("label", "for" to "n") { +"Name" }
                tag("input",
                    "id" to "n",
                    "type" to "text",
                    "name" to "name",
                    "required" to "",
                ) { }
                tag("button", "type" to "submit") { +"Go" }
            }
        }
    }

    @Test
    fun `should keep a redacted secret marked as filled or empty`() = runTest {
        // given - a capture left the secrets' values out, saying only whether
        // each was filled, which is what an agent checking its typing needs
        val input = semanticEvents(tagged = true) {
            "input"(
                "type" to "password",
                "name" to "pw",
                AccessibilityAnnotations.REDACTED to "filled",
            ) { }
            "textarea"("name" to "otp", AccessibilityAnnotations.REDACTED to "empty") { }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("input", "type" to "password", "name" to "pw", "redacted" to "filled") { }
            tag("textarea", "name" to "otp", "redacted" to "empty") { }
        }
    }

    // --- aria ---------------------------------------------------------------

    @Test
    fun `should keep whitelisted aria attributes and drop the rest`() = runTest {
        // given — a typical icon button: the accessible name and interaction
        // state are the only thing telling an agent what it does.
        val input = semanticEvents(tagged = true) {
            "button"(
                "id" to "menu",
                "aria-label" to "Open menu",
                "aria-expanded" to "false",
                "aria-haspopup" to "true",
                "aria-controls" to "menu-list",
                "aria-labelledby" to "x",
                "aria-live" to "polite",
                "role" to "button",
                "class" to "sc-643c51a4-3 dcFqSm",
            ) { +"Menu" }
        }

        // when
        val output = input.simplifyHtml()

        // then — id + accessible-name + actionable state survive; id-reference
        // aria (controls/labelledby), live regions, role, and class are dropped.
        output sameAs semanticEvents {
            tag("button",
                "id" to "menu",
                "aria-label" to "Open menu",
                "aria-expanded" to "false",
                "aria-haspopup" to "true",
            ) { +"Menu" }
        }
    }

    @Test
    fun `should keep aria-label and state on structural and link elements`() = runTest {
        // when
        val input = semanticEvents(tagged = true) {
            "nav"("id" to "n", "aria-label" to "Primary", "class" to "c") {
                "a"(
                    "href" to "/",
                    "aria-label" to "Home",
                    "aria-current" to "page",
                    "class" to "k",
                ) { +"Home" }
            }
        }

        // then — aria keep-set applies to every preserved element, not just forms.
        input.simplifyHtml() sameAs semanticEvents {
            tag("nav", "id" to "n", "aria-label" to "Primary") {
                "a"("href" to "/", "aria-label" to "Home", "aria-current" to "page") { +"Home" }
            }
        }
    }

    @Test
    fun `should keep the remaining aria state attributes`() = runTest {
        // when — the rest of the keep-set, on a single element.
        val input = semanticEvents(tagged = true) {
            "li"(
                "aria-checked" to "true",
                "aria-selected" to "false",
                "aria-pressed" to "mixed",
                "aria-disabled" to "true",
            ) { +"x" }
        }

        // then
        input.simplifyHtml() sameAs semanticEvents {
            "li"(
                "aria-checked" to "true",
                "aria-selected" to "false",
                "aria-pressed" to "mixed",
                "aria-disabled" to "true",
            ) { +"x" }
        }
    }

    @Test
    fun `should drop an aria-hidden element and its entire subtree`() = runTest {
        // given — aria-hidden="true" is hidden from the accessibility tree;
        // drop it like display:none, even though `span` would normally unwrap.
        val input = semanticEvents(tagged = true) {
            "section"("id" to "keep") {
                "p" { +"visible" }
                "span"("aria-hidden" to "true") {
                    "a"("href" to "/x") { +"decorative" }
                    +"icon glyph"
                }
                "p" { +"also visible" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — the hidden subtree (and its link/text) is gone entirely.
        output sameAs semanticEvents {
            tag("section", "id" to "keep") {
                "p" { +"visible" }
                "p" { +"also visible" }
            }
        }
    }

    @Test
    fun `should keep an aria-hidden false element dropping only the attribute`() = runTest {
        // when — only "true" hides; "false" leaves the element, but the
        // attribute itself is not in the keep-set, so it is stripped.
        val input = semanticEvents(tagged = true) {
            "p"("aria-hidden" to "false") { +"shown" }
        }

        // then
        input.simplifyHtml() sameAs semanticEvents {
            "p" { +"shown" }
        }
    }

    // --- role promotion ----------------------------------------------------

    @Test
    fun `should promote a div with role heading and aria-level to a heading`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "div"("role" to "heading", "aria-level" to "3", "class" to "title") {
                +"Section title"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — promoted to h3, role/level/class dropped.
        output sameAs semanticEvents {
            "h3" { +"Section title" }
        }
    }

    @Test
    fun `should default role heading without level to h2`() = runTest {
        // when
        val input = semanticEvents(tagged = true) {
            "div"("role" to "heading") { +"Untitled level" }
        }

        // then — ARIA's default heading level is 2.
        input.simplifyHtml() sameAs semanticEvents {
            "h2" { +"Untitled level" }
        }
    }

    @Test
    fun `should promote landmark and list roles on generic elements`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "div"("role" to "navigation", "id" to "n") {
                "div"("role" to "list") {
                    "div"("role" to "listitem") { +"Home" }
                    "div"("role" to "listitem") { +"About" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("nav", "id" to "n") {
                "ul" {
                    "li" { +"Home" }
                    "li" { +"About" }
                }
            }
        }
    }

    @Test
    fun `should promote role img to an image using the accessible name as alt`() = runTest {
        // given — an icon-only graphic whose only description is its aria-label.
        val input = semanticEvents(tagged = true) {
            "span"("role" to "img", "aria-label" to "Five star rating") {
                +"★★★★★"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — the descriptive children collapse to the accessible name.
        output sameAs semanticEvents {
            "img"("aria-label" to "Five star rating", "alt" to "Five star rating") { }
        }
    }

    @Test
    fun `should name a role img by its title when it has no aria-label`() = runTest {
        // given — an initials avatar, whose only name is its `title` (accname
        // step 2I, the tooltip attribute)
        val input = semanticEvents(tagged = true) {
            "x-avatar"("role" to "img", "title" to "Jane Doe") { +"JD" }
            "span"("role" to "img", "aria-label" to "Rocket", "title" to "Launch") { +"🚀" }
        }

        // when
        val output = input.simplifyHtml()

        // then — aria-label still wins over title
        output sameAs semanticEvents {
            "img"("alt" to "Jane Doe") { }
            "img"("aria-label" to "Rocket", "alt" to "Rocket") { }
        }
    }

    @Test
    fun `should promote role separator to a thematic break`() = runTest {
        // when
        val input = semanticEvents(tagged = true) {
            "div"("role" to "separator") { }
        }

        // then
        input.simplifyHtml() sameAs semanticEvents {
            "hr" { }
        }
    }

    @Test
    fun `should keep a focusable separator as a control carrying its ref and value`() = runTest {
        // given — a focusable separator is a splitter widget (ARIA), not a
        // thematic break: a `---` would drop the ref, the name and the value
        val input = semanticEvents(tagged = true) {
            "x-splitter"(
                "role" to "separator",
                "tabindex" to "0",
                "aria-valuenow" to "50",
                "aria-label" to "Resize",
                AccessibilityAnnotations.REF to "7",
            ) { }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf(AccessibilityAnnotations.REF))

        // then
        output sameAs semanticEvents {
            tag(
                "x-splitter",
                "role" to "separator",
                "aria-valuenow" to "50",
                "aria-label" to "Resize",
                AccessibilityAnnotations.REF to "7",
            ) { }
        }
    }

    @Test
    fun `should not turn a focusable separator into a thematic break when its ref is not kept`() = runTest {
        // given — issue #200: a splitter widget is no thematic break whether or
        // not the caller keeps its ref, so the outcome does not hang on RefMode
        val input = semanticEvents(tagged = true) {
            +"Left"
            "div"("role" to "separator", "aria-label" to "Resize", AccessibilityAnnotations.REF to "7") { }
            +"Right"
        }

        // when
        val output = input.simplifyHtml()

        // then — unwrapped like any other generic element
        output sameAs semanticEvents {
            +"Left"
            +"Right"
        }
    }

    @Test
    fun `should keep the value of a generic control built on a div`() = runTest {
        // given — a slider made of a `<div>`: its value is its state
        val input = semanticEvents(tagged = true) {
            "div"(
                "role" to "slider",
                "aria-valuenow" to "3",
                "aria-valuemin" to "1",
                "aria-valuemax" to "5",
                "aria-valuetext" to "3 stars",
                AccessibilityAnnotations.REF to "4",
            ) { }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf(AccessibilityAnnotations.REF))

        // then
        output sameAs semanticEvents {
            tag(
                "div",
                "role" to "slider",
                "aria-valuenow" to "3",
                "aria-valuemin" to "1",
                "aria-valuemax" to "5",
                "aria-valuetext" to "3 stars",
                AccessibilityAnnotations.REF to "4",
            ) { }
        }
    }

    @Test
    fun `should not promote a block role inside running text`() = runTest {
        // given — a paragraph holds only inline content, so a heading, a list
        // item, a separator or a cell there cannot become a Markdown block
        val input = semanticEvents(tagged = true) {
            "p" {
                +"Hello "
                "x-name"("role" to "heading") { +"World" }
                +" and "
                "span"("role" to "listitem") { +"A" }
                +" "
                "span"("role" to "separator") { }
                +" "
                "span"("role" to "gridcell") { +"x" }
                +" end"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — the elements unwrap into the running text
        output sameAs semanticEvents {
            "p" {
                +"Hello "
                +"World"
                +" and "
                +"A"
                +" "
                +" "
                +"x"
                +" end"
            }
        }
    }

    @Test
    fun `should not promote a block role nested deeper inside running text`() = runTest {
        // given — inside emphasis inside a heading, and inside a role heading
        val input = semanticEvents(tagged = true) {
            "h3" { "b" { "span"("role" to "heading") { +"a" } } }
            "div"("role" to "heading") { "span"("role" to "separator") { } }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h3" { "strong" { +"a" } }
            "h2" { }
        }
    }

    @Test
    fun `should not promote a block role on an inline box`() = runTest {
        // given — the capture laid the element out inline, inside a line of text
        val input = semanticEvents(tagged = true) {
            "div"(AccessibilityAnnotations.DISPLAY to "block") {
                +"Hello "
                "span"("role" to "heading", AccessibilityAnnotations.DISPLAY to "inline") { +"World" }
                +" end"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"Hello "
            +"World"
            +" end"
        }
    }

    @Test
    fun `should promote a block role on a block box`() = runTest {
        // given — a `span` the capture laid out as a block is one
        val input = semanticEvents(tagged = true) {
            "div"(AccessibilityAnnotations.DISPLAY to "block") {
                "span"("role" to "heading", AccessibilityAnnotations.DISPLAY to "block") { +"World" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h2" { +"World" }
        }
    }

    @Test
    fun `should not promote a heading role on an inline-block box`() = runTest {
        // given — an inline-block sits on the line of text around it
        val input = semanticEvents(tagged = true) {
            "div"(AccessibilityAnnotations.DISPLAY to "block") {
                +"Hello "
                "span"("role" to "heading", AccessibilityAnnotations.DISPLAY to "inline-block") { +"World" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"Hello "
            +"World"
        }
    }

    @Test
    fun `should not promote a heading role on an inline flex or inline grid box`() = runTest {
        // given — issue #200: an inline-flex or inline-grid box sits on its
        // line of text like an inline-block one
        val input = semanticEvents(tagged = true) {
            "div"(AccessibilityAnnotations.DISPLAY to "block") {
                +"Price "
                "span"("role" to "heading", AccessibilityAnnotations.DISPLAY to "inline-flex") { +"Sale" }
                +" today "
                "span"("role" to "heading", AccessibilityAnnotations.DISPLAY to "inline-grid") { +"only" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"Price "
            +"Sale"
            +" today "
            +"only"
        }
    }

    @Test
    fun `DIVERGENCE - should promote a block role on an uncaptured span in a div`() = runTest {
        // given — issue #200: with no captured display only running-text tags
        // tell a line of text, so a UA-default inline span still promotes
        val input = semanticEvents(tagged = true) {
            "div" {
                +"Hello "
                "span"("role" to "heading") { +"World" }
                +" end"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"Hello "
            "h2" { +"World" }
            +" end"
        }
    }

    @Test
    fun `should promote a list laid out as an inline flex or inline-block container`() = runTest {
        // given — the container lays its items out as blocks whatever its own
        // box is
        val input = semanticEvents(tagged = true) {
            "div"("role" to "list", AccessibilityAnnotations.DISPLAY to "inline-flex") {
                "div"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "block") { +"A" }
                "div"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "block") { +"B" }
            }
            "div"("role" to "list", AccessibilityAnnotations.DISPLAY to "inline-block") {
                "div"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "block") { +"C" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "ul" {
                "li" { +"A" }
                "li" { +"B" }
            }
            "ul" {
                "li" { +"C" }
            }
        }
    }

    @Test
    fun `should promote a table and a grid laid out as inline table or inline grid`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "div"("role" to "table", AccessibilityAnnotations.DISPLAY to "inline-table") {
                "div"("role" to "row", AccessibilityAnnotations.DISPLAY to "table-row") {
                    "div"("role" to "cell", AccessibilityAnnotations.DISPLAY to "table-cell") { +"a" }
                }
            }
            "div"("role" to "grid", AccessibilityAnnotations.DISPLAY to "inline-grid") {
                "div"("role" to "row", AccessibilityAnnotations.DISPLAY to "contents") {
                    "div"("role" to "gridcell", AccessibilityAnnotations.DISPLAY to "block") { +"b" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" { "tr" { "td" { +"a" } } }
            "table" { "tr" { "td" { +"b" } } }
        }
    }

    @Test
    fun `should not promote a block role inside a table cell`() = runTest {
        // given — a GFM cell holds one line, native or promoted
        val input = semanticEvents(tagged = true) {
            "table" {
                "tr" {
                    "td" { "div"("role" to "heading") { +"Total" } }
                }
            }
            "div"("role" to "table") {
                "div"("role" to "row") {
                    "div"("role" to "cell") {
                        "div"("role" to "separator") { }
                        +"x"
                    }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" { "tr" { "td" { +"Total" } } }
            "table" { "tr" { "td" { +"x" } } }
        }
    }

    @Test
    fun `should promote container roles on an inline box holding blocks`() = runTest {
        // given — an unstyled custom element computes `display: inline`
        // whatever it holds: block children make it block-in-inline layout,
        // not a line of text
        val input = semanticEvents(tagged = true) {
            "app-nav"("role" to "navigation", AccessibilityAnnotations.DISPLAY to "inline") {
                "div"("role" to "list", AccessibilityAnnotations.DISPLAY to "block") {
                    "div"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "block") { +"Home" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("nav") {
                "ul" {
                    "li" { +"Home" }
                }
            }
        }
    }

    @Test
    fun `should promote a list and its items all laid out as inline boxes`() = runTest {
        // given — only a heading, a paragraph or a separator sits in a line of
        // text; a list keeps its items whatever boxes they are
        val input = semanticEvents(tagged = true) {
            "span"("role" to "list", AccessibilityAnnotations.DISPLAY to "inline") {
                "span"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "inline") { +"A" }
                "span"("role" to "listitem", AccessibilityAnnotations.DISPLAY to "inline") { +"B" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "ul" {
                "li" { +"A" }
                "li" { +"B" }
            }
        }
    }

    @Test
    fun `should promote block roles inside inline formatting as native blocks are`() = runTest {
        // given — a `<b><ul>` keeps its list and a `<strong><h2>` its heading
        // (the renderer opens the raw tag as a block), so roles do the same
        val input = semanticEvents(tagged = true) {
            "b" {
                "div"("role" to "list") {
                    "div"("role" to "listitem") { +"a" }
                }
            }
            "strong" {
                "div"("role" to "heading") { +"b" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("b") {
                "ul" {
                    "li" { +"a" }
                }
            }
            tag("strong") {
                "h2" { +"b" }
            }
        }
    }

    @Test
    fun `should not promote a block role inside a code role`() = runTest {
        // given — inline code holds running text
        val input = semanticEvents(tagged = true) {
            "span"("role" to "code") { "span"("role" to "heading") { +"x" } }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "code" { +"x" }
        }
    }

    @Test
    fun `should promote the cells of a grid laid out as inline boxes`() = runTest {
        // given — a cell's place is decided by its row, whatever box it is
        val input = semanticEvents(tagged = true) {
            "div"("role" to "table", AccessibilityAnnotations.DISPLAY to "block") {
                "div"("role" to "row", AccessibilityAnnotations.DISPLAY to "block") {
                    "span"("role" to "cell", AccessibilityAnnotations.DISPLAY to "inline-block") { +"a" }
                    "span"("role" to "cell", AccessibilityAnnotations.DISPLAY to "inline-block") { +"b" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" {
                "tr" {
                    "td" { +"a" }
                    "td" { +"b" }
                }
            }
        }
    }

    @Test
    fun `should unwrap a role presentation element keeping its children`() = runTest {
        // given — role="presentation" strips this element's own semantics (a
        // normally-preserved nav) while its content still flows through. Note we
        // do not propagate presentation to required-owned descendants, so this
        // demonstrates the single-element unwrap.
        val input = semanticEvents(tagged = true) {
            "nav"("role" to "presentation") {
                "p" { +"laid out" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — the nav semantics are gone, the paragraph survives.
        output sameAs semanticEvents {
            "p" { +"laid out" }
        }
    }

    @Test
    fun `should unwrap a role presentation element carrying only its display`() = runTest {
        // given — the capture records a display on every element, and the
        // pipeline keeps it for the whitespace normalizer; that alone must not
        // turn a presentational wrapper into a raw tag
        val input = semanticEvents(tagged = true) {
            "div"("role" to "presentation", AccessibilityAnnotations.DISPLAY to "block") {
                +"Hello"
            }
            "table"("role" to "none", AccessibilityAnnotations.DISPLAY to "table") {
                "p" { +"laid out" }
            }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf(AccessibilityAnnotations.DISPLAY))

        // then
        output sameAs semanticEvents {
            +"Hello"
            "p" { +"laid out" }
        }
    }

    @Test
    fun `should promote the ARIA grid family to a table`() = runTest {
        // given — a data grid built on divs.
        val input = semanticEvents(tagged = true) {
            "div"("role" to "table") {
                "div"("role" to "row") {
                    "div"("role" to "columnheader") { +"Name" }
                    "div"("role" to "columnheader") { +"Role" }
                }
                "div"("role" to "row") {
                    "div"("role" to "cell") { +"Ada" }
                    "div"("role" to "cell") { +"Pioneer" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" {
                "tr" {
                    "th" { +"Name" }
                    "th" { +"Role" }
                }
                "tr" {
                    "td" { +"Ada" }
                    "td" { +"Pioneer" }
                }
            }
        }
    }

    @Test
    fun `should let a native tag win over a redundant role`() = runTest {
        // given — role on an element that already has the semantics natively.
        val input = semanticEvents(tagged = true) {
            "nav"("id" to "main-nav", "role" to "navigation", "class" to "menu") {
                +"links"
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — stays nav with id; role and class dropped.
        output sameAs semanticEvents {
            tag("nav", "id" to "main-nav") { +"links" }
        }
    }

    @Test
    fun `should promote by the first token of a role token list`() = runTest {
        // given — `role` is a whitespace-separated token list (the later tokens
        // are fallbacks for older readers), in any ASCII case, padded or not
        val input = semanticEvents(tagged = true) {
            "div"("role" to "heading presentation", "aria-level" to "3") { +"Fallbacks" }
            "div"("role" to " LIST\t") {
                "div"("role" to "listitem\ngroup") { +"Padded" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h3" { +"Fallbacks" }
            "ul" {
                "li" { +"Padded" }
            }
        }
    }

    @Test
    fun `should promote by the first recognised token of a role list`() = runTest {
        // given — a browser takes the first role token it recognises (WAI-ARIA
        // 1.2 §7.1), skipping an unknown one and an abstract role an author
        // must not use, so Chrome reads both as their second token
        val input = semanticEvents(tagged = true) {
            "div"("role" to "foo heading", "aria-level" to "3") { +"Unknown first" }
            "div"("role" to "landmark navigation") { +"Abstract first" }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h3" { +"Unknown first" }
            tag("nav") { +"Abstract first" }
        }
    }

    @Test
    fun `should read a role list of only unrecognised tokens as no role`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "div"("role" to "foo section") { +"No role" }
        }

        // when
        val output = input.simplifyHtml()

        // then — a generic container, unwrapped
        output sameAs semanticEvents {
            +"No role"
        }
    }

    @Test
    fun `should unwrap by a presentation role after an unrecognised token`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "nav"("role" to "foo presentation") {
                "p" { +"laid out" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"laid out" }
        }
    }

    @Test
    fun `should unwrap by a presentation role as the first token`() = runTest {
        // given — the later tokens are fallbacks, never read
        val input = semanticEvents(tagged = true) {
            "nav"("role" to "presentation heading") {
                "p" { +"laid out" }
            }
            "div"("role" to "none list") {
                "div"("role" to "listitem") { +"orphan" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"laid out" }
            "li" { +"orphan" }
        }
    }

    @Test
    fun `should fall back to h2 for an aria-level below 1 or not an integer`() = runTest {
        // given — ARIA's `aria-level` is an integer >= 1; an invalid one is
        // ignored, leaving the heading at its default level 2, while a valid one
        // deeper than Markdown's six levels is clamped
        val input = semanticEvents(tagged = true) {
            "div"("role" to "heading", "aria-level" to " 4 ") { +"padded" }
            "div"("role" to "heading", "aria-level" to "0") { +"zero" }
            "div"("role" to "heading", "aria-level" to "-1") { +"negative" }
            "div"("role" to "heading", "aria-level" to "first") { +"word" }
            "div"("role" to "heading", "aria-level" to "12") { +"deep" }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h4" { +"padded" }
            "h2" { +"zero" }
            "h2" { +"negative" }
            "h2" { +"word" }
            "h6" { +"deep" }
        }
    }

    @Test
    fun `should promote a role on a custom element`() = runTest {
        // given — a web component is a generic container the catch-all would
        // unwrap, the modern div soup: Material Web's `md-list` / `md-list-item`
        // / `md-divider` carry their semantics only as a `role` on the host
        val input = semanticEvents(tagged = true) {
            "x-title"("role" to "heading", "aria-level" to "4") { +"Settings" }
            "md-list"("role" to "list") {
                "md-list-item"("role" to "listitem") { +"Wi-Fi" }
                "md-divider"("role" to "separator") { }
                "md-list-item"("role" to "listitem") { +"Bluetooth" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h4" { +"Settings" }
            "ul" {
                "li" { +"Wi-Fi" }
                "hr" { }
                "li" { +"Bluetooth" }
            }
        }
    }

    @Test
    fun `should promote the deprecated directory role to a list`() = runTest {
        // given — ARIA 1.2 deprecates `directory` as a synonym of `list`
        val input = semanticEvents(tagged = true) {
            "div"("role" to "directory") {
                "div"("role" to "listitem") { +"Chapter 1" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "ul" {
                "li" { +"Chapter 1" }
            }
        }
    }

    @Test
    fun `should keep an option of a listbox a control rather than a list item`() = runTest {
        // given — a listbox is a widget, not a list: its options are what an
        // agent acts on, so they keep the role saying what they are
        val input = semanticEvents(tagged = true) {
            "div"("role" to "listbox") {
                "div"("role" to "option", AccessibilityAnnotations.REF to "7") { +"Berlin" }
            }
        }

        // when
        val output = input.simplifyHtml(keepAttributes = setOf(AccessibilityAnnotations.REF))

        // then
        output sameAs semanticEvents {
            tag("div", "role" to "option", AccessibilityAnnotations.REF to "7") { +"Berlin" }
        }
    }

    // --- metadata extraction (frontmatter) ---------------------------------

    @Test
    fun `should emit frontmatter from html lang and head metadata`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html"("lang" to "en") {
                "head" {
                    "title" { +"Hello" }
                    "meta"("name" to "author", "content" to "Alice") { }
                    "meta"("name" to "description", "content" to "A doc") { }
                }
                "body" {
                    "p" { +"body text" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        // Metadata is emitted as the parser's structured front matter (one
        // `entry` per item), so the Markdown renderer writes actual key/value
        // lines between the `---` fences.
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"en" }
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "description") { +"A doc" }
            }
            "p" { +"body text" }
        }
    }

    @Test
    fun `should skip meta without name or content attribute`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("charset" to "utf-8") { }
                    "meta"("http-equiv" to "X-UA-Compatible", "content" to "IE=edge") { }
                    "meta"("name" to "description", "content" to "A doc") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — only the name+content meta survives
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +"A doc" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop technical noise meta names from frontmatter`() = runTest {
        // given — a mix of content-signal and technical / verification meta
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "description", "content" to "A doc") { }
                    "meta"("name" to "viewport", "content" to "width=device-width") { }
                    "meta"("name" to "generator", "content" to "SomeCMS 1.0") { }
                    "meta"("name" to "theme-color", "content" to "#fff") { }
                    "meta"("name" to "msapplication-TileColor", "content" to "#fff") { }
                    "meta"("name" to "robots", "content" to "index,follow") { }
                    "meta"("name" to "google-site-verification", "content" to "abc") { }
                    "meta"("name" to "author", "content" to "Alice") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — only the content-bearing names survive
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +"A doc" }
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop application-state meta values from frontmatter`() = runTest {
        // given — single-page-app state serialised into <meta content>, the
        // shapes that swamped LinkedIn's front matter (issue #82)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "__init", "content" to "{\"a\":1}") { }
                    "meta"("name" to "storage-inventory", "content" to "  [[1,2],[3]]") { }
                    "meta"("name" to "como-err", "content" to "[{\"x\":1}]") { }
                    "meta"("name" to "empty-object", "content" to "{}") { }
                    "meta"("name" to "feed/config/environment", "content" to "%7B%22x%22%3A1%7D") { }
                    "meta"("name" to "jam/config/environment", "content" to "%7b%7d") { }
                    "meta"("name" to "spaced", "content" to "%5B%20%7B%22a%22%3A1%7D%20%5D") { }
                    "meta"("name" to "description", "content" to "Save {50%} today") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — only a value that *is* a JSON object, or an array that is
        // not a flat list of scalars, raw or percent-encoded, marks state
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +"Save {50%} today" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep meta values opening with a bracketed or braced tag`() = runTest {
        // given — human-readable prefixes, not JSON objects or arrays, even
        // when the value also ends with a bracket
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "description", "content" to "[Solved] How to fix X") { }
                    "meta"("name" to "og:title", "content" to "[PDF] Annual report") { }
                    "meta"("name" to "abstract", "content" to "[1] Introduction") { }
                    "meta"("name" to "twitter:title", "content" to "[2024] Annual report [PDF]") { }
                    "meta"("name" to "summary", "content" to "[1] Intro, see [2]") { }
                    "meta"("name" to "og:description", "content" to "{Kotlin} Multiplatform guide") { }
                    "meta"("name" to "subject", "content" to "%5BDraft%5D notes") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +"[Solved] How to fix X" }
                "entry"("key" to "og:title") { +"[PDF] Annual report" }
                "entry"("key" to "abstract") { +"[1] Introduction" }
                "entry"("key" to "twitter:title") { +"[2024] Annual report [PDF]" }
                "entry"("key" to "summary") { +"[1] Intro, see [2]" }
                "entry"("key" to "og:description") { +"{Kotlin} Multiplatform guide" }
                "entry"("key" to "subject") { +"%5BDraft%5D notes" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop meta values longer than the cap unless they read as text`() = runTest {
        // given — past the cap only prose survives: a long abstract, in a
        // script written with spaces or without
        val abstract = "Background: we study the effect of X on Y. ".repeat(110)
        val cjkAbstract = "本研究では大規模言語モデルの挙動を分析した。".repeat(200)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "blob", "content" to "x".repeat(4097)) { }
                    "meta"("name" to "hashes", "content" to "0123456789abcdef, ".repeat(300)) { }
                    "meta"("name" to "truncated-json", "content" to "{\"id\": 1, \"tags\": [\"a\", \"b\"], ".repeat(150)) { }
                    "meta"("name" to "short-blob", "content" to "y".repeat(4096)) { }
                    "meta"("name" to "citation_abstract", "content" to abstract) { }
                    "meta"("name" to "dc.description", "content" to cjkAbstract) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "short-blob") { +"y".repeat(4096) }
                "entry"("key" to "citation_abstract") { +abstract }
                "entry"("key" to "dc.description") { +cjkAbstract }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop JSON state serialised into a JSON string`() = runTest {
        // given — a single-page-app double encoding, and one nested deeper;
        // a quoted phrase and a JSON string of words stay metadata
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "app-state", "content" to "\"{\\\"user\\\":{\\\"id\\\":1}}\"") { }
                    "meta"("name" to "app-state-2", "content" to "\"\\\"[{\\\\\\\"id\\\\\\\":1}]\\\"\"") { }
                    "meta"("name" to "description", "content" to "\"Hello\" world") { }
                    "meta"("name" to "subject", "content" to "\"{Draft} notes\"") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +"\"Hello\" world" }
                "entry"("key" to "subject") { +"\"{Draft} notes\"" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop state percent-encoded inside a JSON string or more than once`() = runTest {
        // given — encoding state once more, in either layer, must not hide it
        val state = "{\"modulePrefix\":\"app\"}"
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "app/config", "content" to "\"${state.percentEncoded()}\"") { }
                    "meta"("name" to "app/config-2", "content" to state.percentEncoded().percentEncoded()) { }
                    "meta"("name" to "subject", "content" to "\"50%25 off\"") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "subject") { +"\"50%25 off\"" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop state with invisible chars at its edges`() = runTest {
        // given — a byte order mark, NBSP or zero-width space carries nothing
        // for a reader, so it must not hide the JSON behind it
        val state = "{\"user\":{\"id\":1}}"
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "init", "content" to "\uFEFF$state") { }
                    "meta"("name" to "init-2", "content" to "\u00A0$state\u200B") { }
                    "meta"("name" to "init-3", "content" to "\"\uFEFF${state.replace("\"", "\\\"")}\"") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"text" }
        }
    }

    @Test
    fun `should undo at most eight layers of encoding in all`() = runTest {
        // given — JSON-string and percent layers alternating count against one
        // budget, so a value past it costs no more passes and is kept
        val state = "{\"a\":1}"
        fun String.jsonString() = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val eight = (1..4).fold(state) { value, _ -> value.jsonString().percentEncoded() }
        val nine = eight.jsonString()
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "eight", "content" to eight) { }
                    "meta"("name" to "nine", "content" to nine) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "nine") { +nine }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep long text written in supplementary-plane letters or emoji`() = runTest {
        // given — each of these letters and emoji is a UTF-16 surrogate pair
        val extensionB = "\uD840\uDC00\uD840\uDC01\uD840\uDC02。".repeat(700)
        val emoji = "Party \uD83C\uDF89\uD83C\uDF89\uD83C\uDF89\uD83C\uDF89 time! ".repeat(200)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "description", "content" to extensionB) { }
                    "meta"("name" to "og:description", "content" to emoji) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +extensionB }
                "entry"("key" to "og:description") { +emoji }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a long unspaced run of letters of a script written with spaces`() = runTest {
        // given — Latin, Greek and Cyrillic are written with spaces, so a
        // letter of theirs breaks no word, accented or not; Thai is not, so a
        // long Thai text without spaces is kept
        val latin = "àéîõüçñ".repeat(700)
        val greek = "αβγδεζη".repeat(700)
        val cyrillic = "абвгдеж".repeat(700)
        val thai = "ภาษาไทยเขียนติดกันโดยไม่เว้นวรรค".repeat(150)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "latin", "content" to latin) { }
                    "meta"("name" to "greek", "content" to greek) { }
                    "meta"("name" to "cyrillic", "content" to cyrillic) { }
                    "meta"("name" to "description", "content" to thai) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +thai }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep long text in scripts writing vowels as combining marks`() = runTest {
        // given — Devanagari matras and viramas, and Arabic harakat, are marks
        // (Mn / Mc), not letters: under half of these chars are letters
        val hindi = "किन्तु प्रत्येक व्यक्ति की स्वतन्त्रता सुनिश्चित है। ".repeat(100)
        val arabic = "بِسْمِ ٱللَّٰهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ ".repeat(150)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "description", "content" to hindi) { }
                    "meta"("name" to "og:description", "content" to arabic) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +hindi }
                "entry"("key" to "og:description") { +arabic }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a JSON array of JSON-encoded state`() = runTest {
        // given — each element is state serialised into a string, as the
        // same payload unwrapped to a bare JSON string would be
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "app-state", "content" to "[\"{\\\"id\\\":1,\\\"token\\\":\\\"x\\\"}\", \"{\\\"id\\\":2}\"]") { }
                    "meta"("name" to "keywords", "content" to "[\"{Draft}\", \"notes\"]") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "keywords") { +"[\"{Draft}\", \"notes\"]" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep long comma-separated keyword lists`() = runTest {
        // given — list separators break words as spaces do, and long compound
        // words keep a list sparse in breaks; a list of hashes stays dropped
        val compact = (1..600).joinToString(",") { "tag$it" }
        val german = List(100) { "Bundesverfassungsgericht, Rechtsprechung" }.joinToString(", ")
        val semicolons = List(160) { "Verwaltungsgerichtsbarkeit" }.joinToString("; ")
        val hashes = (1..300).joinToString(",") { "0123456789abcdef" }
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to compact) { }
                    "meta"("name" to "news_keywords", "content" to german) { }
                    "meta"("name" to "subject", "content" to semicolons) { }
                    "meta"("name" to "hashes", "content" to hashes) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "keywords") { +compact }
                "entry"("key" to "news_keywords") { +german }
                "entry"("key" to "subject") { +semicolons }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep a long list of URLs`() = runTest {
        // given — path separators break a URL into words; base64, which
        // holds a slash only now and then, stays dropped
        val urls = (1..150).joinToString(" ") { "https://www.example.org/reference/article-$it" }
        val base64 = "QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo/abc+".repeat(120)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "citation_references", "content" to urls) { }
                    "meta"("name" to "blob", "content" to base64) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "citation_references") { +urls }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should judge a long flat JSON array by its words and not its quotes and commas`() = runTest {
        // given — both past the cap; the quotes and commas serialising the
        // words are not the punctuation of state, a list of hashes still is
        val words = (1..600).joinToString(",", "[", "]") { "\"tag$it\"" }
        val hashes = (1..300).joinToString(",", "[", "]") { "\"0123456789abcdef\"" }
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to words) { }
                    "meta"("name" to "hashes", "content" to hashes) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "keywords") { +words }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should measure a flat JSON array by its elements as the same list written plainly`() = runTest {
        // given — over the cap as written, under it once the quotes and
        // commas are gone: short, as the same hashes written plainly are
        val jsonHashes = (1..380).joinToString(",", "[", "]") { "\"a1b2c3d4\"" }
        val plainHashes = (1..380).joinToString(" ") { "a1b2c3d4" }
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "json-hashes", "content" to jsonHashes) { }
                    "meta"("name" to "plain-hashes", "content" to plainHashes) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "json-hashes") { +jsonHashes }
                "entry"("key" to "plain-hashes") { +plainHashes }
            }
            "p" { +"text" }
        }
    }


    @Test
    fun `should judge a flat JSON array too long to parse as written`() = runTest {
        // given — words, but far past anything metadata holds: parsing it
        // would cost many times its size, so its quotes and commas count
        val words = (1..10000).joinToString(",", "[", "]") { "\"lorem\"" }
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to words) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a long array holding a nested element unless it reads as text`() = runTest {
        // given — state if it parses, a blob if it does not; neither is text
        val state = (1..600).joinToString(",", "[", "]") { "[$it,$it]" }
        val truncated = state.dropLast(1)
        // the nested element need not come first
        val late = (1..600).joinToString(",", "[\"x\",", "]") { "{\"id\":$it}" }
        val lateTruncated = late.dropLast(1)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "state", "content" to state) { }
                    "meta"("name" to "truncated", "content" to truncated) { }
                    "meta"("name" to "late", "content" to late) { }
                    "meta"("name" to "late-truncated", "content" to lateTruncated) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"text" }
        }
    }

    @Test
    fun `should judge the length of a percent-encoded value as it is written`() = runTest {
        // given — a value is written to the front matter still encoded, so
        // prose whose escapes run past the cap is as opaque there as a blob,
        // while a short encoded value is kept
        val longProse = "本研究では大規模言語モデルの挙動を分析した。".repeat(30).percentEncoded()
        val shortProse = "本研究では大規模言語モデルの挙動を分析した。".percentEncoded()
        val blob = ("A" + "x".repeat(5000)).percentEncoded()
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "description", "content" to longProse) { }
                    "meta"("name" to "blob", "content" to blob) { }
                    "meta"("name" to "abstract", "content" to shortProse) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "abstract") { +shortProse }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a long JSON object even when its content reads as text`() = runTest {
        // given — an over-long value that reads as text is still parsed, so
        // state wrapping prose is not kept for its prose
        val prose = "A study of how language models behave in long dialogues. ".repeat(100)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "state", "content" to "{\"text\": \"$prose\"}") { }
                    "meta"("name" to "description", "content" to prose) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +prose }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a value too long to parse opening like JSON without parsing it`() = runTest {
        // given — far past anything metadata holds, a value opening like a
        // JSON object, array or string, or a percent escape is judged by
        // that alone, so no page-controlled value is parsed whatever its size;
        // plain prose that long is still kept
        val prose = "A study of how language models behave in long dialogues. ".repeat(1200)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "quoted", "content" to "\"$prose\"") { }
                    "meta"("name" to "state", "content" to "{\"text\": \"$prose\"}") { }
                    "meta"("name" to "description", "content" to prose) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +prose }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep bracketed human text holding a nested bracket`() = runTest {
        // given — a bare word is no JSON value, so these are no nested JSON
        // arrays however leniently a parser reads them
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to "[foo, [bar]]") { }
                    "meta"("name" to "description", "content" to "[[Wiki]]") { }
                    "meta"("name" to "state", "content" to "[[\"a\", 1, true, null, -2.5e3]]") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "keywords") { +"[foo, [bar]]" }
                "entry"("key" to "description") { +"[[Wiki]]" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a long value made of emoji`() = runTest {
        // given — an emoji is no letter, so a blob encoded as emoji does not
        // read as text, while styled letters of the supplementary planes and
        // CJK Extension B ideographs do
        val emoji = "\uD83D\uDE00\uD83D\uDC4D\uD83C\uDF89 ".repeat(1500)
        val styled = "\uD835\uDC07\uD835\uDC1E\uD835\uDC25\uD835\uDC25\uD835\uDC28 ".repeat(1000)
        val cjk = "\uD840\uDC00\uD840\uDC01\uD840\uDC02".repeat(1500)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "state", "content" to emoji) { }
                    "meta"("name" to "description", "content" to styled) { }
                    "meta"("name" to "abstract", "content" to cjk) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "description") { +styled }
                "entry"("key" to "abstract") { +cjk }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should not decode a percent escape made of non-ASCII digits`() = runTest {
        // given — an Arabic-Indic seven is no hex digit, so this is not a
        // percent-encoded JSON object but text
        val value = "%\u0667B%22a%22%3A1%7D"
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "config", "content" to value) { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "config") { +value }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should keep malformed JSON-looking meta values as text without throwing`() = runTest {
        // given — page-controlled input the JSON parser rejects in any way
        val malformed = listOf(
            "[\"\\u12\"]",
            "{\"a\":\"\\",
            "[1e99999999999999999999]",
            "[".repeat(2000) + "]".repeat(1999),
            "{\"a\":\"\u0000\"",
        )
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    malformed.forEachIndexed { i, value ->
                        "meta"("name" to "m$i", "content" to value) { }
                    }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                malformed.forEachIndexed { i, value ->
                    "entry"("key" to "m$i") { +value }
                }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop blank meta values from frontmatter`() = runTest {
        // given — an NBSP-only value tells a reader as little as a blank one
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to "") { }
                    "meta"("name" to "abstract", "content" to " \t\n") { }
                    "meta"("name" to "separator", "content" to "\u00A0") { }
                    "meta"("name" to "section/topic", "content" to "Politics") { }
                    "meta"("name" to "description", "content" to "A doc") { }
                    "meta"("name" to "og:title", "content" to "Hello") { }
                    "meta"("name" to "author", "content" to "Alice") { }
                    "meta"("name" to "article:published_time", "content" to "2026-09-27T10:00:00Z") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — ordinary metadata survives, a `/` in the name included
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "section/topic") { +"Politics" }
                "entry"("key" to "description") { +"A doc" }
                "entry"("key" to "og:title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "article:published_time") { +"2026-09-27T10:00:00Z" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should skip a blank html lang in favour of a lang meta`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html"("lang" to " ") {
                "head" {
                    "meta"("name" to "lang", "content" to "de") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"de" }
            }
            "p" { +"x" }
        }
    }


    @Test
    fun `should trim invisible chars around the html lang`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html"("lang" to "\uFEFFen\u200B") {
                "head" { }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"en" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should trim invisible chars around a lang meta`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "lang", "content" to "\u200Bde\uFEFF") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"de" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should trim HTML whitespace around the html lang`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html"("lang" to " en\n") {
                "head" { }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"en" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should trim HTML whitespace around a lang meta`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "LANG", "content" to "\tde\n") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"de" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should prefer html lang over a lang meta in any letter case`() = runTest {
        // given — the document language is the root element's attribute
        val input = semanticEvents(tagged = true) {
            "html"("lang" to "en") {
                "head" {
                    "meta"("name" to "Lang", "content" to "de") { }
                    "meta"("name" to "lang", "content" to "fr") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"en" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should spell a lang meta in any letter case as the lang key`() = runTest {
        // given — without <html lang> the meta is the only language there is,
        // and the front matter says so in the key wrapInHtmlDocument reads
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "LANG", "content" to "de") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"de" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep the first non-blank title when head holds several`() = runTest {
        // given — e.g. after a client-side navigation (issue #82)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"  " }
                    "title" { +"A" }
                    "title" { +"B" }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — not "AB", not "B"
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should prefer the title element over a title meta preceding it`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "title", "content" to "SEO blurb") { }
                    "title" { +"Actual Page" }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Actual Page" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should prefer the title element over a title meta following it`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"Actual Page" }
                    "meta"("name" to "title", "content" to "SEO blurb") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Actual Page" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should prefer the title element over a title meta in any letter case`() = runTest {
        // given — meta names are matched case-insensitively (HTML §4.2.5)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "Title", "content" to "SEO blurb") { }
                    "title" { +"Actual Page" }
                    "meta"("name" to "TITLE", "content" to "Other blurb") { }
                    "meta"("name" to "author", "content" to "Alice") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — a single title, at the position of the first candidate
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Actual Page" }
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep the first non-blank title meta when there is no title element`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "author", "content" to "Alice") { }
                    "meta"("name" to "title", "content" to "First") { }
                    "meta"("name" to "Title", "content" to "Second") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { +"First" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep the bidi marks at the edges of a title`() = runTest {
        // given — a right-to-left title ends in a right-to-left mark on
        // purpose, keeping its punctuation on the right side; an isolate
        // likewise opens the title of an embedded direction
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +" \uFEFF\u05E9\u05DC\u05D5\u05DD!\u200F " }
                    "meta"("name" to "og:title", "content" to "\u2067\u05E9\u05DC\u05D5\u05DD\u2069") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"\u05E9\u05DC\u05D5\u05DD!\u200F" }
                "entry"("key" to "og:title") { +"\u2067\u05E9\u05DC\u05D5\u05DD\u2069" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should trim invisible format chars at the edges of a title`() = runTest {
        // given — a byte order mark and a zero-width space show nothing, at
        // an edge they would only force the title into quotes
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"\uFEFFMy\u200BPage\u200B" }
                    "meta"("name" to "Title", "content" to "\u200BIgnored") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"My\u200BPage" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep non-breaking spaces inside a title trimming the edges`() = runTest {
        // given — NBSP inside is content, not HTML whitespace, like in a meta
        // value; at the edges it is padding, which would only force the
        // title into quotes
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +" \u00A0Page\u00A0One\u00A0\n" }
                    "title" { +"Later" }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Page\u00A0One" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep a flat JSON list of scalars in frontmatter`() = runTest {
        // given — a list a person writes, not serialised state — an empty
        // one, one percent-encoded, and one whose bare words JSON would read
        // as flags or `null` included
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "keywords", "content" to "[\"Kotlin\",\"Multiplatform\"]") { }
                    "meta"("name" to "article:tag", "content" to "[\"politics\"]") { }
                    "meta"("name" to "citation_volume", "content" to "[2024]") { }
                    "meta"("name" to "chapters", "content" to "[1, 2, 3]") { }
                    "meta"("name" to "label", "content" to "[PDF]") { }
                    "meta"("name" to "none", "content" to "[]") { }
                    "meta"("name" to "none-spaced", "content" to "[ ]") { }
                    "meta"("name" to "encoded", "content" to "%5B%22a%22%5D") { }
                    "meta"("name" to "nothing", "content" to "[null]") { }
                    "meta"("name" to "answer", "content" to "[true]") { }
                    "meta"("name" to "options", "content" to "[true, false]") { }
                    "meta"("name" to "encoded-flag", "content" to "%5Btrue%5D") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "keywords") { +"[\"Kotlin\",\"Multiplatform\"]" }
                "entry"("key" to "article:tag") { +"[\"politics\"]" }
                "entry"("key" to "citation_volume") { +"[2024]" }
                "entry"("key" to "chapters") { +"[1, 2, 3]" }
                "entry"("key" to "label") { +"[PDF]" }
                "entry"("key" to "none") { +"[]" }
                "entry"("key" to "none-spaced") { +"[ ]" }
                "entry"("key" to "encoded") { +"%5B%22a%22%5D" }
                "entry"("key" to "nothing") { +"[null]" }
                "entry"("key" to "answer") { +"[true]" }
                "entry"("key" to "options") { +"[true, false]" }
                "entry"("key" to "encoded-flag") { +"%5Btrue%5D" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should drop a malformed-JSON-looking value only when it parses`() = runTest {
        // given — not JSON, so kept as text: trailing commas, crossed brackets
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "a", "content" to "[1,]") { }
                    "meta"("name" to "b", "content" to "{\"a\":1,}") { }
                    "meta"("name" to "c", "content" to "[}") { }
                    "meta"("name" to "d", "content" to "{draft}") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "a") { +"[1,]" }
                "entry"("key" to "b") { +"{\"a\":1,}" }
                "entry"("key" to "c") { +"[}" }
                "entry"("key" to "d") { +"{draft}" }
            }
            "p" { +"text" }
        }
    }

    @Test
    fun `should skip a title of non-breaking spaces only`() = runTest {
        // given — blank as ensureFrontmatterTitle judges it, which would
        // otherwise replace it and lose the later title
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"\u00A0\u00A0" }
                    "title" { +"Real Page" }
                    "meta"("name" to "title", "content" to "\u00A0") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real Page" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should skip a title of invisible format chars only`() = runTest {
        // given — a zero-width space or a byte order mark is not whitespace,
        // yet shows nothing
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"\u200B" }
                    "meta"("name" to "title", "content" to "Real Page") { }
                    "meta"("name" to "description", "content" to "\uFEFF\u200B") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real Page" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should skip a title of blank-rendering letters only`() = runTest {
        // given — a Hangul filler or a blank Braille pattern is a letter or a
        // symbol, yet shows nothing: the common trick for a blank name
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"\u3164" }
                    "meta"("name" to "title", "content" to "Real Page") { }
                    "meta"("name" to "description", "content" to "\u115F\u1160\uFFA0\u2800") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real Page" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should strip and collapse a title meta like a title element`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "title", "content" to "  SEO\n    blurb\n") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"SEO blurb" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should keep the first of meta names differing only in letter case`() = runTest {
        // given — meta names are ASCII case-insensitive (HTML §4.2.5)
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "Description", "content" to "First") { }
                    "meta"("name" to "author", "content" to "Alice") { }
                    "meta"("name" to "description", "content" to "Second") { }
                    "meta"("name" to "AUTHOR", "content" to "Bob") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "Description") { +"First" }
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should fold only ASCII letter case in meta names`() = runTest {
        // given — a dotless ı is not an i, whatever Unicode case folding says
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"Page" }
                    "meta"("name" to "t\u0131tle", "content" to "Other") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Page" }
                "entry"("key" to "t\u0131tle") { +"Other" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should fall back to a title meta when no title element is present`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "title", "content" to "SEO blurb") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"SEO blurb" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should not emit frontmatter when head yields no metadata`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("charset" to "utf-8") { }
                }
                "body" { "p" { +"text" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"text" }
        }
    }

    @Test
    fun `should swallow loose text inside head`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html"("lang" to "en") {
                "head" {
                    +"  whitespace and noise  "
                    "title" { +"T" }
                    +"more noise"
                }
                "body" { "p" { +"body" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — no stray text in output
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "lang") { +"en" }
                "entry"("key" to "title") { +"T" }
            }
            "p" { +"body" }
        }
    }

    @Test
    fun `should trim title text whitespace`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"  Spaced Title  " }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Spaced Title" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should collapse whitespace inside a pretty-printed title`() = runTest {
        // given — like document.title, which strips and collapses ASCII
        // whitespace; the NBSP is content and stays
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"\n    Foo\n    Bar\u00A0\u00A0Baz\n  " }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Foo Bar\u00A0\u00A0Baz" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should drop marks nested inside title and keep only their text`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" {
                        +"Hello "
                        "em" { +"World" }
                    }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — the nested <em> is dropped, its text is captured into title
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello World" }
            }
            "p" { +"x" }
        }
    }

    @Test
    fun `should emit metadata keys and values verbatim`() = runTest {
        // given — YAML quoting is the Markdown renderer's concern; here a key
        // with `:`, a value with `:` and `"`, and a reserved literal are all
        // plain strings
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "meta"("name" to "og:title", "content" to "Hello") { }
                    "meta"("name" to "summary", "content" to "Title: \"Special\"") { }
                    "meta"("name" to "live", "content" to "true") { }
                }
                "body" { "p" { +"x" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "og:title") { +"Hello" }
                "entry"("key" to "summary") { +"Title: \"Special\"" }
                "entry"("key" to "live") { +"true" }
            }
            "p" { +"x" }
        }
    }

    // --- caller keep-attributes --------------------------------------------

    @Test
    fun `should keep a caller-requested attribute on otherwise-kept elements`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "a"("href" to "/x", "golemId" to "1", "class" to "c") { +"link" }
                "img"("src" to "/i.png", "alt" to "pic", "golemId" to "2") { }
                "em"("golemId" to "3") { +"italic" }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf("golemId")
        )

        // then — golemId survives alongside each element's own whitelist; the
        // `em` becomes a tag, since Markdown emphasis has no syntax to carry it
        output sameAs semanticEvents {
            "a"("href" to "/x", "golemId" to "1") { +"link" }
            "img"("src" to "/i.png", "alt" to "pic", "golemId" to "2") { }
            tag("em", "golemId" to "3") { +"italic" }
        }
    }

    @Test
    fun `should promote an otherwise-unwrapped element that carries a keep-attribute`() = runTest {
        // given — a span normally unwraps; one carrying the keep-attribute is
        // promoted to a preserved wrapper so the correlation id is not lost.
        val input = semanticEvents(tagged = true) {
            "body" {
                "span"("golemId" to "1", "class" to "c") { +"tracked" }
                "span"("class" to "c") { +"plain" }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf("golemId")
        )

        // then — tracked span preserved (golemId only), plain span still unwrapped
        output sameAs semanticEvents {
            tag("span", "golemId" to "1") { +"tracked" }
            +"plain"
        }
    }

    @Test
    fun `should keep role and accessible name on a generic element carrying a ref`() = runTest {
        // given — Gmail builds its checkbox, star and toolbar controls out of
        // `div`/`span` that carry nothing but `role` and ARIA name/state.
        val input = semanticEvents(tagged = true) {
            "body" {
                "div"(
                    "role" to "checkbox",
                    "aria-checked" to "false",
                    "aria-labelledby" to ":1qi",
                    "class" to "oZ-jc",
                    AccessibilityAnnotations.REF to "137"
                ) { }
                "span"(
                    "role" to "button",
                    "aria-label" to "Not starred",
                    "data-tooltip" to "Not starred",
                    AccessibilityAnnotations.REF to "138"
                ) { }
                "span"("role" to "button", "aria-label" to "no ref") { +"plain" }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf(AccessibilityAnnotations.REF)
        )

        // then — the ref-carrying controls keep role + ARIA name/state, the
        // id-reference and presentational noise go, and an element without a
        // ref still unwraps.
        output sameAs semanticEvents {
            tag(
                "div",
                "role" to "checkbox",
                "aria-checked" to "false",
                AccessibilityAnnotations.REF to "137"
            ) { }
            tag(
                "span",
                "role" to "button",
                "aria-label" to "Not starred",
                AccessibilityAnnotations.REF to "138"
            ) { }
            +"plain"
        }
    }

    @Test
    fun `should promote a div with role dialog claiming modality to a dialog`() = runTest {
        // given — `aria-modal` is the author's claim that the dialog blocks the
        // page, the one thing a `<dialog>` in the output tells the agent.
        val input = semanticEvents(tagged = true) {
            "div"("role" to "dialog", "aria-modal" to "true", "aria-label" to "Consent", "class" to "nH") {
                "p" { +"body" }
            }
            "div"("role" to "alertdialog", "aria-modal" to "true") { +"Are you sure?" }
        }

        // when
        val output = input.simplifyHtml()

        // then — `open`, since a `<dialog>` without it renders hidden, and an
        // alert dialog keeps its role, the one thing telling it apart
        output sameAs semanticEvents {
            tag("dialog", "open" to "", "aria-label" to "Consent", "aria-modal" to "true") {
                "p" { +"body" }
            }
            tag("dialog", "open" to "", "role" to "alertdialog", "aria-modal" to "true") { +"Are you sure?" }
        }
    }

    @Test
    fun `should keep a div with role dialog not claiming modality as a section`() = runTest {
        // given — a closed native `<dialog>` is `display: none`, so surviving
        // means shown; a `<div role="dialog">` makes no such promise (drawers
        // and popovers hidden by a transform or `opacity: 0` keep their role),
        // so without `aria-modal` it is a labelled region, not a blocking modal.
        val input = semanticEvents(tagged = true) {
            "div"("role" to "dialog", "aria-label" to "Compose: New Message", "class" to "nH") {
                "p" { +"body" }
            }
            "div"("role" to "alertdialog", "aria-modal" to "false") { +"Saved" }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("section", "role" to "dialog", "aria-label" to "Compose: New Message") {
                "p" { +"body" }
            }
            tag("section", "role" to "alertdialog", "aria-modal" to "false") { +"Saved" }
        }
    }

    @Test
    fun `should not resurrect a dropped or aria-hidden subtree via a keep-attribute`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "script"("golemId" to "1") { +"code" }
                "span"("aria-hidden" to "true", "golemId" to "2") { +"hidden" }
                "p" { +"visible" }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf("golemId")
        )

        // then — the keep-attribute does not override drop / aria-hidden
        output sameAs semanticEvents {
            "p" { +"visible" }
        }
    }

    // --- unrecognised elements ----------------------------------------------

    @Test
    fun `should unwrap a custom element keeping its whole subtree`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "my-widget" {
                    "h2" { +"Heading inside a web component" }
                    "p" { +"paragraph inside a web component" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "h2" { +"Heading inside a web component" }
            "p" { +"paragraph inside a web component" }
        }
    }

    @Test
    fun `should unwrap a display contents wrapper keeping the button inside`() = runTest {
        // given — the Brave SERP shape: buttons wrapped in a Svelte wrapper
        val input = semanticEvents(tagged = true) {
            "body" {
                "svelte-css-wrapper"("style" to "display: contents;") {
                    "button"("id" to "go") { +"Search" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("button", "id" to "go") { +"Search" }
        }
    }

    @Test
    fun `should unwrap picture keeping the responsive image`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "picture" {
                    "source"("srcset" to "wide.png", "media" to "(min-width: 800px)") { }
                    "img"("src" to "narrow.png", "alt" to "A cat") { }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "img"("src" to "narrow.png", "alt" to "A cat") { }
        }
    }

    @Test
    fun `should unwrap a slot keeping its fallback content`() = runTest {
        // given - a `<slot>` lives inside a shadow root, which the DOM walker
        // never enters, so it only reaches here from parsed HTML source. Its
        // children are then fallback content and the tag itself means nothing
        // to a reader.
        val input = semanticEvents(tagged = true) {
            "body" {
                "slot"("name" to "label") { +"in slot" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"in slot"
        }
    }

    @Test
    fun `should keep menu as a tag wrapping a Markdown list`() = runTest {
        // given - `<menu>` is a toolbar of commands, not a bullet list, and
        // Markdown cannot express that: renaming it to `ul` would render the
        // items correctly but throw the distinction away. Keeping the tag and
        // nesting a synthetic `ul` inside it preserves both — the wrapper says
        // what the fragment is, the list renders as `- ` items.
        val input = semanticEvents(tagged = true) {
            "body" {
                "menu"("id" to "toolbar", "class" to "bar") {
                    "li" { +"Home" }
                    "li" { +"About" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("menu", "id" to "toolbar") {
                "ul" {
                    "li" { +"Home" }
                    "li" { +"About" }
                }
            }
        }
    }

    @Test
    fun `should preserve a dialog that survived accessibility filtering`() = runTest {
        // given - a closed dialog is `display:none` per the UA stylesheet, so
        // anything reaching this operator is on screen; that it is a dialog
        // (usually a blocking modal) is content-level information.
        val input = semanticEvents(tagged = true) {
            "body" {
                "dialog"("id" to "consent", "open" to "true", "aria-modal" to "true") {
                    "p" { +"in dialog" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — `open` is kept (normalised), or a browser rendering the
        // output would hide the dialog the page showed
        output sameAs semanticEvents {
            tag("dialog", "open" to "", "id" to "consent", "aria-modal" to "true") {
                "p" { +"in dialog" }
            }
        }
    }

    @Test
    fun `should mark a captured dialog as shown`() = runTest {
        // given — captured, so surviving accessibility filtering means it was
        // laid out, whether the page opened it with `open` or with CSS
        val input = semanticEvents(tagged = true) {
            "dialog"(AccessibilityAnnotations.DISPLAY to "block") {
                "p" { +"in dialog" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("dialog", "open" to "") {
                "p" { +"in dialog" }
            }
        }
    }

    @Test
    fun `should not mark an uncaptured closed dialog as shown`() = runTest {
        // given — a parsed or hand-built stream: no display verdict, so only
        // the markup can say the dialog is open, and this one does not
        val input = semanticEvents(tagged = true) {
            "dialog"("id" to "confirm") {
                "p" { +"Delete everything?" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("dialog", "id" to "confirm") {
                "p" { +"Delete everything?" }
            }
        }
    }


    @Test
    fun `should mark a dialog shown in a dump that left block out`() = runTest {
        // given — a dump captured before every display was recorded left a
        // plain `block` out, so a dialog the page showed through CSS carries
        // no display of its own; that the stream is a capture shows earlier
        val input = semanticEvents(tagged = true) {
            "body" {
                "span"(AccessibilityAnnotations.DISPLAY to "inline") { +"Menu" }
                "dialog"("class" to "cookie") {
                    "p" { +"Accept cookies?" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            +"Menu"
            tag("dialog", "open" to "") {
                "p" { +"Accept cookies?" }
            }
        }
    }

    @Test
    fun `should preserve the search element`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "search"("id" to "site-search", "class" to "box") { "p" { +"in search" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("search", "id" to "site-search") { "p" { +"in search" } }
        }
    }

    @Test
    fun `should promote role search to the search element`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "div"("role" to "search") { "p" { +"find" } }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("search") { "p" { +"find" } }
        }
    }

    @Test
    fun `should preserve a table caption`() = runTest {
        // given - the caption is a data table's accessible name, so flattening
        // it into the table's content loses real information.
        val input = semanticEvents(tagged = true) {
            "body" {
                "table" {
                    "caption"("id" to "cap", "class" to "cap") { +"Q3 revenue" }
                    "tr" { "td" { +"1" } }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "table" {
                "caption"("id" to "cap") { +"Q3 revenue" }
                "tr" { "td" { +"1" } }
            }
        }
    }

    @Test
    fun `should preserve ruby annotations`() = runTest {
        // given - unwrapping glues the annotation onto its base text
        // (`漢字` + `kanji` -> `漢字kanji`); the annotation is parallel to
        // the base, not sequential, so no separator can repair it.
        val input = semanticEvents(tagged = true) {
            "body" {
                "p" {
                    "ruby"("class" to "furigana") {
                        +"漢字"
                        "rp" { +"(" }
                        "rt" { +"kanji" }
                        "rp" { +")" }
                    }
                    +" is hard"
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" {
                tag("ruby") {
                    +"漢字"
                    tag("rp") { +"(" }
                    tag("rt") { +"kanji" }
                    tag("rp") { +")" }
                }
                +" is hard"
            }
        }
    }

    @Test
    fun `should drop an svg subtree instead of unwrapping it`() = runTest {
        // given
        val input = semanticEvents(tagged = true) {
            "body" {
                "svg"("viewBox" to "0 0 16 16") {
                    "defs" {
                        "linearGradient"("id" to "g") {
                            "stop"("offset" to "0") { }
                        }
                    }
                    "title" { +"Logo" }
                    "path"("d" to "M0 0h16v16H0z") { }
                }
                "p" { +"after" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then — no vector noise, and the nested <title> does not leak
        // into the frontmatter
        output sameAs semanticEvents {
            "p" { +"after" }
        }
    }

    @Test
    fun `should keep the source of embedded content and drop only its fallbacks`() = runTest {
        // given - the children of these elements are fallback content for a
        // renderer we have no equivalent for, but the element itself points at
        // a resource a reader may want to fetch.
        val input = semanticEvents(tagged = true) {
            "body" {
                "iframe"("src" to "embed.html", "title" to "Consent", "class" to "x") { +"fallback" }
                "video"("src" to "clip.mp4", "poster" to "p.jpg") { "track"("src" to "c.vtt") { } }
                "audio"("src" to "a.mp3") { +"no audio support" }
                "object"("data" to "a.pdf", "type" to "application/pdf") { +"no object support" }
                "embed"("src" to "a.swf", "type" to "application/x-shockwave-flash") { }
                "p" { +"after" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("iframe", "src" to "embed.html", "title" to "Consent") { }
            tag("video", "src" to "clip.mp4", "poster" to "p.jpg") { }
            tag("audio", "src" to "a.mp3") { }
            tag("object", "data" to "a.pdf", "type" to "application/pdf") { }
            tag("embed", "src" to "a.swf", "type" to "application/x-shockwave-flash") { }
            "p" { +"after" }
        }
    }

    @Test
    fun `should drop the data uri payload of embedded content`() = runTest {
        // given - a `data:` poster, object or frame source is kilobytes of
        // base64 a model cannot use, like a `data:` image (issue #142)
        val input = semanticEvents(tagged = true) {
            "body" {
                "video"("src" to "clip.mp4", "poster" to "data:image/jpeg;base64,/9j/4AAQ") { }
                "object"("data" to " DATA:image/svg+xml,%3Csvg%3E", "type" to "image/svg+xml") { }
                "iframe"("src" to "data:text/html,%3Cp%3Ehi", "title" to "Ad") { }
                "embed"("src" to "a.swf") { }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            tag("video", "src" to "clip.mp4") { }
            tag("object", "type" to "image/svg+xml") { }
            tag("iframe", "title" to "Ad") { }
            tag("embed", "src" to "a.swf") { }
        }
    }

    @Test
    fun `should keep the data uri payload of embedded content when preserving graphics`() = runTest {
        // given - SvgMode.PRESERVE renders for a reader, who sees a poster
        // whatever its format, as it keeps a `data:` image
        val input = semanticEvents(tagged = true) {
            "body" {
                "video"("src" to "clip.mp4", "poster" to "data:image/jpeg;base64,/9j/4AAQ") { }
            }
        }

        // when
        val output = input.simplifyHtml(svgMode = SvgMode.PRESERVE)

        // then
        output sameAs semanticEvents {
            tag("video", "src" to "clip.mp4", "poster" to "data:image/jpeg;base64,/9j/4AAQ") { }
        }
    }

    @Test
    fun `should drop the srcdoc of an iframe whose document is already nested`() = runTest {
        // given - a `srcdoc` frame is same-origin by definition, so the capture
        // nests the document the attribute describes inside the `<iframe>`;
        // keeping the attribute would emit that whole document a second time,
        // as an escaped HTML string on the raw tag
        val input = semanticEvents(tagged = true) {
            "body" {
                "iframe"("id" to "frame", "srcdoc" to "<button>Inner</button>") {
                    "html" {
                        "head" { }
                        "body" { "button" { +"Inner" } }
                    }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then - the document is rendered in place, the attribute is not
        output sameAs semanticEvents {
            tag("iframe", "id" to "frame") {
                tag("button") { +"Inner" }
            }
        }
    }

    @Test
    fun `should render the document a legacy frame embeds like an iframe`() = runTest {
        // given - a frameset page: the JS walker and the CDP capture both nest a
        // same-origin document inside a `<frame>` exactly as inside an `<iframe>`
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" { "title" { +"Page" } }
                "frameset"("cols" to "20%,80%") {
                    "frame"("src" to "nav.html", "name" to "nav", "noresize" to "noresize") {
                        "html" {
                            "head" { "title" { +"Navigation" } }
                            "body" { "p" { +"nav content" } }
                        }
                    }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then - the frame's body is page content, its head is not the page's
        // frontmatter
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Page" }
            }
            tag("frame", "src" to "nav.html", "name" to "nav") {
                "p" { +"nav content" }
            }
        }
    }

    @Test
    fun `should still drop a canvas and a template with their content`() = runTest {
        // given - a `<canvas>` has no source to point at (its pixels are drawn
        // by script) and a `<template>` is inert until script instantiates it,
        // so neither has a resource a reader could follow.
        val input = semanticEvents(tagged = true) {
            "body" {
                "canvas"("id" to "chart") { +"no canvas support" }
                "template" { "p" { +"inert" } }
                "p" { +"after" }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "p" { +"after" }
        }
    }

    @Test
    fun `should keep swallowing head noise reached through an unrecognised element`() = runTest {
        // given — the catch-all unwraps <x-config>, but head content is not
        // document content
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"Page" }
                    "x-config" { +"""{"tracking":true}""" }
                }
                "body" {
                    "p" { +"content" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Page" }
            }
            "p" { +"content" }
        }
    }

    @Test
    fun `should keep swallowing a head element nested in an unrecognised head element`() = runTest {
        // given - a hand-built or `parse()`-sourced stream (Chrome's parser
        // relocates unknown elements out of <head>) where an unrecognised head
        // child holds a real tag: still head content, not a paragraph
        val input = semanticEvents(tagged = true) {
            "html" {
                "head" {
                    "title" { +"Page" }
                    "x-config" {
                        "p" { +"not content" }
                        "meta"("name" to "description", "content" to "still metadata") { }
                    }
                }
                "body" {
                    "p" { +"content" }
                }
            }
        }

        // when
        val output = input.simplifyHtml()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Page" }
                "entry"("key" to "description") { +"still metadata" }
            }
            "p" { +"content" }
        }
    }


    @Test
    fun `should keep a preserved svg minus scripts and hidden parts and capture annotations`() = runTest {
        // given - PRESERVE keeps the graphic for a reader, which is no reason
        // to hand that reader a script, a part the author hid, or the capture's
        // own bookkeeping
        val input = semanticEvents(tagged = true) {
            "body" {
                "svg"("viewBox" to "0 0 16 16", "data-markanywhere-display" to "inline") {
                    "g"("aria-hidden" to "true") { "path"("d" to "M1 1") { } }
                    "script" { +"alert(1)" }
                    "path"("d" to "M0 0", "data-markanywhere-ref" to "7") { }
                }
            }
        }

        // when
        val output = input.simplifyHtml(svgMode = SvgMode.PRESERVE)

        // then
        output sameAs semanticEvents(tagged = true) {
            "svg"("viewBox" to "0 0 16 16") {
                "path"("d" to "M0 0") { }
            }
        }
    }

    @Test
    fun `should keep a requested attribute on a preserved svg element`() = runTest {
        // given - the pipeline asks simplify to carry the ref through so the
        // encode step can rewrite it
        val input = semanticEvents(tagged = true) {
            "body" {
                "svg"("data-markanywhere-ref" to "7", "data-markanywhere-display" to "inline") {
                    "path"("d" to "M0 0") { }
                }
            }
        }

        // when
        val output = input.simplifyHtml(
            keepAttributes = setOf("data-markanywhere-ref"),
            svgMode = SvgMode.PRESERVE,
        )

        // then
        output sameAs semanticEvents(tagged = true) {
            "svg"("data-markanywhere-ref" to "7") {
                "path"("d" to "M0 0") { }
            }
        }
    }

}

// Every byte as a `%XX` escape of its UTF-8 encoding.
private fun String.percentEncoded(): String = encodeToByteArray().joinToString("") {
    "%" + (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
}
