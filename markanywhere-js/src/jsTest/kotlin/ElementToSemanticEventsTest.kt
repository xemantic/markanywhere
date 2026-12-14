/*
 * Copyright 2025-2026 Kazimierz Pogoda / Xemantic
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

package com.xemantic.markanywhere.js

import com.xemantic.markanywhere.dump.AccessibilityAnnotations.REDACTED
import com.xemantic.markanywhere.dump.AccessibilityAnnotations.SCROLLABLE
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.test.sameAs
import kotlinx.browser.document
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class ElementToSemanticEventsTest {

    @Test
    fun `should convert document body to Flow of SemanticEvents`() = runTest {
        // given
        val html = """
            <h1>Title</h1>
            <p>Lorem ipsum</p>
        """.trimIndent()
        document.body!!.innerHTML = html

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "h1" {
                    +"Title"
                }
                +"\n"
                "p" {
                    +"Lorem ipsum"
                }
            }
        }
    }

    @Test
    fun `should convert document body with attributes to Flow of SemanticEvents`() = runTest {
        // given
        val html = """
            <h1 id="main-title" class="header">Title</h1>
            <p class="content">Lorem ipsum</p>
            <a href="https://example.com" target="_blank">Link</a>
        """.trimIndent()
        document.body!!.innerHTML = html

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "h1"("id" to "main-title", "class" to "header") {
                    +"Title"
                }
                +"\n"
                "p"("class" to "content") {
                    +"Lorem ipsum"
                }
                +"\n"
                "a"("href" to "https://example.com", "target" to "_blank") {
                    +"Link"
                }
            }
        }
    }

    @Test
    fun `should convert simple text`() = runTest {
        // given
        document.body!!.innerHTML = "Hello, World!"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                +"Hello, World!"
            }
        }
    }

    @Test
    fun `should convert single paragraph`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Lorem ipsum</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Lorem ipsum"
                }
            }
        }
    }

    @Test
    fun `should convert nested inline elements`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Some <strong>bold</strong> text</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Some "
                    "strong" {
                        +"bold"
                    }
                    +" text"
                }
            }
        }
    }

    @Test
    fun `should convert deeply nested structure`() = runTest {
        // given
        document.body!!.innerHTML = """
            <article><header><h1>Main Title</h1></header><section><p>First paragraph</p></section></article>
        """.trimIndent()

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "article" {
                    "header" {
                        "h1" {
                            +"Main Title"
                        }
                    }
                    "section" {
                        "p" {
                            +"First paragraph"
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should convert multiple sibling elements`() = runTest {
        // given
        document.body!!.innerHTML = "<p>First</p><p>Second</p><p>Third</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"First"
                }
                "p" {
                    +"Second"
                }
                "p" {
                    +"Third"
                }
            }
        }
    }

    @Test
    fun `should convert inline elements within text`() = runTest {
        // given
        document.body!!.innerHTML = "<p>This is <em>emphasized</em> and <strong>strong</strong> text.</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"This is "
                    "em" {
                        +"emphasized"
                    }
                    +" and "
                    "strong" {
                        +"strong"
                    }
                    +" text."
                }
            }
        }
    }

    @Test
    fun `should convert unordered list`() = runTest {
        // given
        document.body!!.innerHTML = "<ul><li>Item 1</li><li>Item 2</li><li>Item 3</li></ul>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "ul" {
                    "li" {
                        +"Item 1"
                    }
                    "li" {
                        +"Item 2"
                    }
                    "li" {
                        +"Item 3"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert ordered list`() = runTest {
        // given
        document.body!!.innerHTML = "<ol><li>First</li><li>Second</li></ol>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "ol" {
                    "li" {
                        +"First"
                    }
                    "li" {
                        +"Second"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert nested list`() = runTest {
        // given
        document.body!!.innerHTML = "<ul><li>Item 1<ul><li>Nested 1</li><li>Nested 2</li></ul></li><li>Item 2</li></ul>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "ul" {
                    "li" {
                        +"Item 1"
                        "ul" {
                            "li" {
                                +"Nested 1"
                            }
                            "li" {
                                +"Nested 2"
                            }
                        }
                    }
                    "li" {
                        +"Item 2"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert empty element`() = runTest {
        // given
        document.body!!.innerHTML = "<span></span>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "span" {}
            }
        }
    }

    @Test
    fun `should convert mixed content with text and elements`() = runTest {
        // given
        document.body!!.innerHTML = "Start <b>middle</b> end"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                +"Start "
                "b" {
                    +"middle"
                }
                +" end"
            }
        }
    }

    @Test
    fun `should convert table structure`() = runTest {
        // given
        document.body!!.innerHTML = """
            <table><thead><tr><th>Header 1</th><th>Header 2</th></tr></thead><tbody><tr><td>Cell 1</td><td>Cell 2</td></tr></tbody></table>
        """.trimIndent()

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "table" {
                    "thead" {
                        "tr" {
                            "th" {
                                +"Header 1"
                            }
                            "th" {
                                +"Header 2"
                            }
                        }
                    }
                    "tbody" {
                        "tr" {
                            "td" {
                                +"Cell 1"
                            }
                            "td" {
                                +"Cell 2"
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should convert code block`() = runTest {
        // given
        document.body!!.innerHTML = "<pre><code>fun main() = println(\"Hello\")</code></pre>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "pre" {
                    "code" {
                        +"fun main() = println(\"Hello\")"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert inline code`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Use the <code>println()</code> function</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Use the "
                    "code" {
                        +"println()"
                    }
                    +" function"
                }
            }
        }
    }

    @Test
    fun `should convert blockquote`() = runTest {
        // given
        document.body!!.innerHTML = "<blockquote><p>A wise quote.</p></blockquote>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "blockquote" {
                    "p" {
                        +"A wise quote."
                    }
                }
            }
        }
    }

    @Test
    fun `should convert nested blockquote`() = runTest {
        // given
        document.body!!.innerHTML = "<blockquote><p>Outer quote</p><blockquote><p>Inner quote</p></blockquote></blockquote>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "blockquote" {
                    "p" {
                        +"Outer quote"
                    }
                    "blockquote" {
                        "p" {
                            +"Inner quote"
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should convert definition list`() = runTest {
        // given
        document.body!!.innerHTML = "<dl><dt>Term 1</dt><dd>Definition 1</dd><dt>Term 2</dt><dd>Definition 2</dd></dl>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "dl" {
                    "dt" {
                        +"Term 1"
                    }
                    "dd" {
                        +"Definition 1"
                    }
                    "dt" {
                        +"Term 2"
                    }
                    "dd" {
                        +"Definition 2"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert all heading levels`() = runTest {
        // given
        document.body!!.innerHTML = "<h1>H1</h1><h2>H2</h2><h3>H3</h3><h4>H4</h4><h5>H5</h5><h6>H6</h6>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "h1" { +"H1" }
                "h2" { +"H2" }
                "h3" { +"H3" }
                "h4" { +"H4" }
                "h5" { +"H5" }
                "h6" { +"H6" }
            }
        }
    }

    @Test
    fun `should convert deeply nested inline elements`() = runTest {
        // given
        document.body!!.innerHTML = "<p>This is <strong><em>bold italic</em></strong> text</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"This is "
                    "strong" {
                        "em" {
                            +"bold italic"
                        }
                    }
                    +" text"
                }
            }
        }
    }

    @Test
    fun `should convert figure with figcaption`() = runTest {
        // given
        document.body!!.innerHTML = """<figure><img src="image.png" alt="An image"><figcaption>Figure 1</figcaption></figure>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "figure" {
                    "img"("src" to "image.png", "alt" to "An image") {}
                    "figcaption" {
                        +"Figure 1"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert details and summary`() = runTest {
        // given
        document.body!!.innerHTML = "<details><summary>Click to expand</summary><p>Hidden content</p></details>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "details" {
                    "summary" {
                        +"Click to expand"
                    }
                    "p" {
                        +"Hidden content"
                    }
                }
            }
        }
    }

    @Test
    fun `should convert subscript and superscript`() = runTest {
        // given
        document.body!!.innerHTML = "<p>H<sub>2</sub>O and x<sup>2</sup></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"H"
                    "sub" { +"2" }
                    +"O and x"
                    "sup" { +"2" }
                }
            }
        }
    }

    @Test
    fun `should convert strikethrough and inserted text`() = runTest {
        // given
        document.body!!.innerHTML = "<p>This is <del>deleted</del> and <ins>inserted</ins> text</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"This is "
                    "del" { +"deleted" }
                    +" and "
                    "ins" { +"inserted" }
                    +" text"
                }
            }
        }
    }

    @Test
    fun `should convert mark highlight element`() = runTest {
        // given
        document.body!!.innerHTML = "<p>This is <mark>highlighted</mark> text</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"This is "
                    "mark" { +"highlighted" }
                    +" text"
                }
            }
        }
    }

    @Test
    fun `should convert kbd element`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Press <kbd>Ctrl</kbd>+<kbd>C</kbd> to copy</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Press "
                    "kbd" { +"Ctrl" }
                    +"+"
                    "kbd" { +"C" }
                    +" to copy"
                }
            }
        }
    }

    @Test
    fun `should convert abbr element with title`() = runTest {
        // given
        document.body!!.innerHTML = """<p>The <abbr title="HyperText Markup Language">HTML</abbr> spec</p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"The "
                    "abbr"("title" to "HyperText Markup Language") { +"HTML" }
                    +" spec"
                }
            }
        }
    }

    @Test
    fun `should convert time element with datetime`() = runTest {
        // given
        document.body!!.innerHTML = """<p>Published on <time datetime="2025-01-15">January 15, 2025</time></p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Published on "
                    "time"("datetime" to "2025-01-15") { +"January 15, 2025" }
                }
            }
        }
    }

    @Test
    fun `should convert cite element`() = runTest {
        // given
        document.body!!.innerHTML = "<p>As stated in <cite>The Art of Computer Programming</cite></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"As stated in "
                    "cite" { +"The Art of Computer Programming" }
                }
            }
        }
    }

    @Test
    fun `should convert q inline quote element`() = runTest {
        // given
        document.body!!.innerHTML = "<p>He said <q>Hello world</q></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"He said "
                    "q" { +"Hello world" }
                }
            }
        }
    }

    @Test
    fun `should convert samp and var elements`() = runTest {
        // given
        document.body!!.innerHTML = "<p>The output <samp>result</samp> for variable <var>x</var></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"The output "
                    "samp" { +"result" }
                    +" for variable "
                    "var" { +"x" }
                }
            }
        }
    }

    @Test
    fun `should convert small element`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Main text <small>(fine print)</small></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Main text "
                    "small" { +"(fine print)" }
                }
            }
        }
    }

    @Test
    fun `should convert data element with value`() = runTest {
        // given
        document.body!!.innerHTML = """<p>Price: <data value="49.99">$49.99</data></p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Price: "
                    "data"("value" to "49.99") { +"$49.99" }
                }
            }
        }
    }

    @Test
    fun `should handle unicode content`() = runTest {
        // given
        document.body!!.innerHTML = "<p>Hello 世界! 🌍 Привет мир</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Hello 世界! 🌍 Привет мир"
                }
            }
        }
    }

    @Test
    fun `should extract unescaped HTML special characters from text`() = runTest {
        // given - browser receives escaped HTML entities
        document.body!!.innerHTML = """<p>Use &lt;div&gt; and &lt;span&gt; tags &amp; escape "quotes"</p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then - semantic events contain unescaped text (escaping done on render)
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"""Use <div> and <span> tags & escape "quotes""""
                }
            }
        }
    }

    @Test
    fun `should extract unescaped special characters from attribute values`() = runTest {
        // given - ampersand in URL is escaped in HTML
        document.body!!.innerHTML = """<a href="https://example.com?foo=1&amp;bar=2">Link</a>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then - attribute value is unescaped
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "a"("href" to "https://example.com?foo=1&bar=2") {
                    +"Link"
                }
            }
        }
    }

    @Test
    fun `should extract unescaped quotes from attribute values`() = runTest {
        // given - quotes in attribute are escaped
        document.body!!.innerHTML = """<div data-json="{&quot;key&quot;: &quot;value&quot;}">Content</div>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then - attribute value contains unescaped quotes
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "div"("data-json" to """{"key": "value"}""") {
                    +"Content"
                }
            }
        }
    }

    @Test
    fun `should extract less than and greater than from text`() = runTest {
        // given
        document.body!!.innerHTML = "<p>1 &lt; 2 and 3 &gt; 2</p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"1 < 2 and 3 > 2"
                }
            }
        }
    }

    @Test
    fun `should convert adjacent inline elements without text between them`() = runTest {
        // given
        document.body!!.innerHTML = "<p><strong>bold</strong><em>italic</em></p>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    "strong" { +"bold" }
                    "em" { +"italic" }
                }
            }
        }
    }

    @Test
    fun `should convert list items with inline formatting`() = runTest {
        // given
        document.body!!.innerHTML = "<ul><li>Item with <strong>bold</strong></li><li>Item with <code>code</code></li></ul>"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "ul" {
                    "li" {
                        +"Item with "
                        "strong" { +"bold" }
                    }
                    "li" {
                        +"Item with "
                        "code" { +"code" }
                    }
                }
            }
        }
    }

    @Test
    fun `should convert complete document structure`() = runTest {
        // given
        document.body!!.innerHTML = """
            <h1>Document Title</h1><p>Introduction with <strong>important</strong> information.</p><h2>Section 1</h2><ul><li>Point A</li><li>Point B with <a href="https://example.com">link</a></li></ul><pre class="code">val x = 42</pre>
        """.trimIndent()

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "h1" { +"Document Title" }
                "p" {
                    +"Introduction with "
                    "strong" { +"important" }
                    +" information."
                }
                "h2" { +"Section 1" }
                "ul" {
                    "li" { +"Point A" }
                    "li" {
                        +"Point B with "
                        "a"("href" to "https://example.com") { +"link" }
                    }
                }
                "pre"("class" to "code") {
                    +"val x = 42"
                }
            }
        }
    }

    @Test
    fun `should capture aria-hidden subtree by default`() = runTest {
        // given
        document.body!!.innerHTML =
            """<p>visible</p><p aria-hidden="true">hidden</p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" { +"visible" }
                "p"("aria-hidden" to "true") { +"hidden" }
            }
        }
    }

    @Test
    fun `should not resolve aria-labelledby without the accessibility flag`() = runTest {
        // given
        document.body!!.innerHTML =
            """<button aria-labelledby="lbl"></button><span id="lbl">Download PDF</span>"""

        // when - raw capture leaves the id reference unresolved
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "button"("aria-labelledby" to "lbl") { }
                "span"("id" to "lbl") { +"Download PDF" }
            }
        }
    }

    @Test
    fun `should keep a layout table intact without the accessibility flag`() = runTest {
        // given - same presentation table, but raw 1:1 capture
        document.body!!.innerHTML =
            """<table role="presentation"><tbody><tr><td><p>Left</p></td></tr></tbody></table>"""

        // when - no respectAccessibility, so computedRole is never consulted
        val events = document.body!!.toSemanticEvents()

        // then - the table structure survives verbatim
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "table"("role" to "presentation") {
                    "tbody" {
                        "tr" {
                            "td" {
                                "p" { +"Left" }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should emit each of two adjacent text nodes once`() = runTest {
        // given
        // innerHTML always merges adjacent text into one node, so the two
        // siblings are built with the DOM API — the shape a runtime renderer
        // (React `{a}{b}`, DOM patching) leaves behind.
        val paragraph = document.createElement("p")
        paragraph.appendChild(document.createTextNode("Hello, "))
        paragraph.appendChild(document.createTextNode("world"))
        document.body!!.innerHTML = ""
        document.body!!.appendChild(paragraph)

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p" {
                    +"Hello, "
                    +"world"
                }
            }
        }
    }

    /**
     * Form controls are captured with their live state and their secrets
     * redacted by the rules `CapturePage` applies too, so a dump made in the
     * page and one made over CDP agree.
     */
    @Test
    fun `should capture form controls with their live state`() = runTest {
        // given
        document.body!!.innerHTML = """
            <form><input type="text" id="name" value="preset"><input type="password" id="secret" value="markup-secret"><input type="text" id="pin" style="-webkit-text-security: disc"><textarea id="bio">old bio</textarea><select id="color"><option value="r">Red</option><option value="g">Green</option></select><input type="checkbox" id="agree"></form>
        """.trimIndent()
        fun control(id: String) = document.getElementById(id).asDynamic()
        control("name").value = "Alice"
        control("secret").value = "typed"
        control("bio").value = "new bio"
        control("color").value = "g"
        control("agree").checked = true

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "form" {
                    "input"("type" to "text", "id" to "name", "value" to "Alice") {}
                    "input"("type" to "password", "id" to "secret", REDACTED to "filled") {}
                    "input"(
                        "type" to "text",
                        "id" to "pin",
                        "style" to "-webkit-text-security: disc",
                        REDACTED to "empty"
                    ) {}
                    "textarea"("id" to "bio") { +"new bio" }
                    "select"("id" to "color") {
                        "option"("value" to "r") { +"Red" }
                        "option"("value" to "g", "selected" to "") { +"Green" }
                    }
                    "input"("type" to "checkbox", "id" to "agree", "checked" to "") {}
                }
            }
        }
    }

    /**
     * `getComputedStyle` answers for an element without a layout box too, so
     * a masked field in a hidden wizard step is redacted like a shown one —
     * as the CDP capture, which asks the page the same, does (issue #100).
     */
    @Test
    fun `should redact a masked field that is not laid out`() = runTest {
        // given
        document.body!!.innerHTML = """
            <div hidden style="-webkit-text-security: disc"><input type="text" id="pin" value="2222"></div>
        """.trimIndent()

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "div"("hidden" to "", "style" to "-webkit-text-security: disc") {
                    "input"("type" to "text", "id" to "pin", REDACTED to "filled") {}
                }
            }
        }
    }

    @Test
    fun `should redact which option a secret select has chosen`() = runTest {
        // given - a card expiry month picked from a select
        document.body!!.innerHTML = """
            <select id="month" autocomplete="cc-exp-month"><option value="" selected>Month</option><optgroup label="Summer"><option value="08">08</option></optgroup></select>
        """.trimIndent()
        document.getElementById("month").asDynamic().value = "08"

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "select"("id" to "month", "autocomplete" to "cc-exp-month", REDACTED to "filled") {
                    "option"("value" to "") { +"Month" }
                    "optgroup"("label" to "Summer") {
                        "option"("value" to "08") { +"08" }
                    }
                }
            }
        }
    }

    /**
     * A `multiple` select submits every option it has selected, so a secret
     * one is `filled` once any of them has a value — not judged by the first,
     * which is all its own `value` reports. Issue #190.
     */
    @Test
    fun `should judge a secret multiple select by every option it has selected`() = runTest {
        // given
        document.body!!.innerHTML = """
            <select id="card" autocomplete="cc-number" multiple><option value="" selected>Pick</option><option value="4111" selected>Visa</option></select>
        """.trimIndent()

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "select"("id" to "card", "autocomplete" to "cc-number", "multiple" to "", REDACTED to "filled") {
                    "option"("value" to "") { +"Pick" }
                    "option"("value" to "4111") { +"Visa" }
                }
            }
        }
    }

    @Test
    fun `should drop capture annotations the page authored`() = runTest {
        // given - only a producer may write them: a faked ref or display would
        // be believed downstream, and a ref would make the walk read as a
        // layout capture
        document.body!!.innerHTML =
            """<p data-markanywhere-ref="1" data-markanywhere-display="block" data-x="kept">Hi</p>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "p"("data-x" to "kept") { +"Hi" }
            }
        }
    }

    @Test
    fun `should mark a scroll container a user can scroll`() = runTest {
        // given - Chrome makes a scroll container focusable, which keeps the
        // list role an author removed; nothing in the markup says so
        document.body!!.innerHTML =
            """<ul role="presentation" style="overflow:auto;height:30px;margin:0"><li>a</li><li>b</li><li>c</li><li>d</li></ul>""" +
            """<ul role="presentation" style="overflow:hidden;height:30px;margin:0"><li>a</li><li>b</li><li>c</li><li>d</li></ul>""" +
            """<ul role="presentation" style="overflow:auto;margin:0"><li>a</li></ul>"""

        // when
        val events = document.body!!.toSemanticEvents()

        // then - only the one overflowing along an axis a user can scroll
        events sameAs semanticEvents(tagged = true) {
            "body" {
                "ul"("role" to "presentation", "style" to "overflow:auto;height:30px;margin:0", SCROLLABLE to "true") {
                    "li" { +"a" }; "li" { +"b" }; "li" { +"c" }; "li" { +"d" }
                }
                "ul"("role" to "presentation", "style" to "overflow:hidden;height:30px;margin:0") {
                    "li" { +"a" }; "li" { +"b" }; "li" { +"c" }; "li" { +"d" }
                }
                "ul"("role" to "presentation", "style" to "overflow:auto;margin:0") {
                    "li" { +"a" }
                }
            }
        }
    }

}
