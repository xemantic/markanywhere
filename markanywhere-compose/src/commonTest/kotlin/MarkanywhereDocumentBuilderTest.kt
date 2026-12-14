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

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.sameAs
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.parse.parse
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MarkanywhereDocumentBuilderTest {

    private suspend fun markdown(source: String) = flowOf(source).parse().toMarkanywhereDocument()

    @Test
    fun `should build every GFM block from parsed Markdown`() = runTest {
        // given
        val source = """
            ---
            title: Hi
            tags:
              - a
            ---

            # Title

            foo
            bar *x* `c`

            - [ ] one
            - [x] two

            3. a
            4. b

            | a | b |
            |:-|-:|
            | 1 | 2 |

            ```kotlin
            val x = 1
            ```

            > quote

            ---

            ![img](x.png) and [link](u "t")
        """.trimIndent()

        // when
        val document = markdown(source)

        // then
        document.dump() sameAs """
            frontmatter
              title: Hi
              tags:
                - a
            h1: Title
            p: foo bar <em>x</em> <code>c</code>
            ul
              - [ ]
                p: one
              - [x]
                p: two
            ol start=3
              -
                p: a
              -
                p: b
            table columns=2
              th(left): a | th(right): b
              td(left): 1 | td(right): 2
            code(kotlin):
              |val x = 1
            quote
              p: quote
            hr
            p: <img src=x.png alt=img> and <a href=u title=t>link</a>
        """.trimIndent()
        assert(document.isComplete)
    }

    @Test
    fun `should collapse a soft break to a space and keep a hard break`() = runTest {
        // when
        val document = markdown("soft\nbreak and hard  \nbreak")

        // then
        document.dump() sameAs "p: soft break and hard<br>break"
    }

    @Test
    fun `should keep whitespace inside a code span`() = runTest {
        // when
        val document = markdown("a `x  y` b")

        // then
        document.dump() sameAs "p: a <code>x  y</code> b"
    }

    @Test
    fun `should nest lists and quotes`() = runTest {
        // given
        val source = """
            > - a
            >   - b
            >
            >   > c
        """.trimIndent()

        // when
        val document = markdown(source)

        // then
        document.dump() sameAs """
            quote
              ul
                -
                  p: a
                  ul
                    -
                      p: b
                  quote
                    p: c
        """.trimIndent()
    }

    @Test
    fun `should build display and inline math`() = runTest {
        // given
        val source = """
            $$
            E = mc^2
            $$

            where ${'$'}E${'$'} is energy
        """.trimIndent()

        // when
        val document = markdown(source)

        // then
        document.dump() sameAs """
            math: E = mc^2
            p: where <math>E</math> is energy
        """.trimIndent()
    }

    @Test
    fun `should wrap loose text of an HTML list item in a paragraph`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "ul" {
                "li" { +"a "; "b" { +"bold" } }
                "li" { +"b"; "p" { +"para" } }
            }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs """
            ul
              -
                p: a <strong>bold</strong>
              -
                p: b
                p: para
        """.trimIndent()
    }

    @Test
    fun `should keep an unknown block element as an HTML block`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "div"("class" to "note") {
                +"\n"
                "p" { +"inside" }
                +"\n  loose   text\n"
            }
            "x:think" { +"hmm" }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs """
            <div class=note>
              p: inside
              p: loose text
            <x:think>
              p: hmm
        """.trimIndent()
    }

    @Test
    fun `should drop the content of script style and svg`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "p" {
                +"a"
                "script" { +"alert(1)"; "b" { +"nested" } }
                "svg" { "path"("d" to "M0") {} }
                +"b"
            }
            "style" { +"p { color: red }" }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs "p: ab"
    }

    @Test
    fun `should map HTML phrasing elements to inline styles`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "p" {
                "b" { +"b" }; +" "
                "i" { +"i" }; +" "
                "s" { +"s" }; +" "
                "u" { +"u" }; +" "
                "kbd" { +"k" }; +" "
                "sub" { +"2" }; +" "
                "span" { +"plain" }; +" "
                "a" { +"no href" }
            }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs
                "p: <strong>b</strong> <em>i</em> <del>s</del> <u>u</u> <code>k</code> <sub>2</sub> plain no href"
    }

    @Test
    fun `should break the line around a block element inside a table cell`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "table" {
                "tr" { "th" { +"h1" }; "th" { +"h2" } }
                "tr" { "td" { "p" { +"a" }; "p" { +"b" } } }
            }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs """
            table columns=2
              th: h1 | th: h2
              td: a<br>b
        """.trimIndent()
        val table = document.blocks.single() as Table
        assert(table.header.size == 1 && table.body.size == 1)
    }

    @Test
    fun `should make an item a task only by a checkbox before its content`() = runTest {
        // given
        val events = semanticEvents(tagged = true) {
            "ul" {
                "li" { "p" { +"not "; "input"("type" to "checkbox") {} ; +"a task" } }
            }
        }

        // when
        val document = events.toMarkanywhereDocument()

        // then
        document.dump() sameAs """
            ul
              -
                p: not a task
        """.trimIndent()
    }

    @Test
    fun `should build nested front matter`() = runTest {
        // given
        val source = """
            ---
            author:
              name: Ada
              langs:
                - en
                - fr
            draft: true
            ---
        """.trimIndent()

        // when
        val document = markdown(source)

        // then
        document.dump() sameAs """
            frontmatter
              author:
                name: Ada
                langs:
                  - en
                  - fr
              draft: true
        """.trimIndent()
    }

    @Test
    fun `should reuse every closed block in later snapshots`() = runTest {
        // given
        val builder = MarkanywhereDocumentBuilder()
        val events = semanticEvents {
            "p" { +"first" }
            "ul" { "li" { "p" { +"item" } } }
        }
        events.collect { builder.accept(it) }
        val before = builder.snapshot()

        // when
        builder.accept(SemanticEvent.Mark("p"))
        builder.accept(SemanticEvent.Text("growing"))
        val during = builder.snapshot()
        builder.accept(SemanticEvent.Text(" more"))
        val after = builder.snapshot()

        // then
        assert(during.blocks[0] === before.blocks[0])
        assert(during.blocks[1] === before.blocks[1])
        assert(after.blocks[0] === before.blocks[0])
        assert(after.blocks[1] === before.blocks[1])
        assert(during.blocks[2] !== after.blocks[2])
        assert(during.blocks[2].id == after.blocks[2].id)
        after.dump() sameAs """
            p: first
            ul
              -
                p: item
            p: growing more
        """.trimIndent()
    }

    @Test
    fun `should reuse closed items of a list still open`() = runTest {
        // given
        val builder = MarkanywhereDocumentBuilder()
        semanticEvents {
            mark("ul")
            "li" { "p" { +"one" } }
            mark("li")
            mark("p")
            +"tw"
        }.collect { builder.accept(it) }
        val before = builder.snapshot()

        // when
        builder.accept(SemanticEvent.Text("o"))
        val after = builder.snapshot()

        // then
        val listBefore = before.blocks.single() as ListBlock
        val listAfter = after.blocks.single() as ListBlock
        assert(listBefore !== listAfter)
        assert(listBefore.id == listAfter.id)
        assert(listAfter.items[0] === listBefore.items[0])
        assert(listAfter.items[1] != listBefore.items[1])
    }

    @Test
    fun `should return the same snapshot until the next event`() = runTest {
        // given
        val builder = MarkanywhereDocumentBuilder()
        builder.accept(SemanticEvent.Mark("p"))
        builder.accept(SemanticEvent.Text("x"))

        // when
        val first = builder.snapshot()
        val second = builder.snapshot()

        // then
        assert(first === second)
    }

    @Test
    fun `should extend an open span to the end of a streaming snapshot`() = runTest {
        // given
        val builder = MarkanywhereDocumentBuilder()

        // when
        semanticEvents {
            mark("p")
            +"a "
            mark("strong")
            +"bo"
        }.collect { builder.accept(it) }

        // then
        builder.snapshot().dump() sameAs "p: a <strong>bo</strong>"
        assert(!builder.snapshot().isComplete)
    }

    @Test
    fun `should not show a heading before its first text arrives`() = runTest {
        // given
        val builder = MarkanywhereDocumentBuilder()
        builder.accept(SemanticEvent.Mark("h2"))
        val before = builder.snapshot()

        // when
        builder.accept(SemanticEvent.Text("Hi"))
        val after = builder.snapshot()

        // then
        assert(before.blocks.isEmpty())
        after.dump() sameAs "h2: Hi"
    }

    @Test
    fun `should stream a snapshot after every event ending with the complete document`() = runTest {
        // given
        val events = semanticEvents { "p" { +"a"; +"b" } }

        // when
        val snapshots = mutableListOf<MarkanywhereDocument>()
        events.asMarkanywhereDocuments().collect { snapshots += it }

        // then
        assert(snapshots.size == 5)
        assert(snapshots.dropLast(1).none { it.isComplete })
        assert(snapshots.last().isComplete)
        snapshots.last().dump() sameAs "p: ab"
    }

    @Test
    fun `should refuse an event after the document is complete`() {
        // given
        val builder = MarkanywhereDocumentBuilder()
        builder.complete()

        // when / then
        assertFailsWith<IllegalStateException> {
            builder.accept(SemanticEvent.Text("late"))
        }
    }

}
