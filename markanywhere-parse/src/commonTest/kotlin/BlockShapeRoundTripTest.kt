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

package com.xemantic.markanywhere.parse

import com.xemantic.kotlin.test.sameAs
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.flow.mergeAdjacentText
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.render.renderMarkdown
import com.xemantic.markanywhere.test.divergenceFrom
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * Block shapes the reverse renderer must write so that parsing the Markdown
 * and rendering it again gives the same Markdown (issue #201).
 */
class BlockShapeRoundTripTest {

    // Renders [events], checks the Markdown and that it is a fixpoint of
    // parse → render.
    private suspend fun assertFixpoint(events: Flow<SemanticEvent>, expected: String) {
        // when
        val markdown = events.renderMarkdown()
        val reRendered = flowOf(markdown).parse().renderMarkdown()

        // then
        markdown sameAs expected
        reRendered sameAs markdown
    }

    @Test
    fun `should write a button inside a blockquote inline`() = runTest {
        // given - the parser detects no HTML block in a blockquote, so a
        // closing tag on a line of its own came back as literal text, one
        // more `</button>` on every pass
        val events = semanticEvents {
            "blockquote" {
                "p" {
                    +"a "
                    tag("button") { +"Go" }
                    +" b"
                }
            }
        }

        // when
        assertFixpoint(events, "> a <button>Go</button> b")

        // then
        flowOf("> a <button>Go</button> b").parse().mergeAdjacentText() sameAs events
    }

    @Test
    fun `should write a button directly inside a blockquote on one line`() = runTest {
        assertFixpoint(
            semanticEvents { "blockquote" { tag("button") { +"Go" } } },
            "> <button>Go</button>"
        )
    }

    @Test
    fun `should write an empty button inside a blockquote on one line`() = runTest {
        assertFixpoint(
            semanticEvents { "blockquote" { tag("button") { } } },
            "> <button></button>"
        )
    }

    @Test
    fun `should write a void tag at a blockquote start without a blank line before it`() = runTest {
        assertFixpoint(
            semanticEvents {
                "blockquote" {
                    tag("input", "type" to "checkbox") { }
                    +"x"
                }
            },
            """
                > <input type="checkbox">
                > x
            """.trimIndent()
        )
    }

    @Test
    fun `DIVERGENCE - should lose the closing tag of a button wrapping a paragraph inside a blockquote`() = runTest {
        // given - no raw tag can wrap a block in a blockquote: the parser
        // closes inline HTML at the line end, so the closing tag is literal
        // text on re-parse; it stays literal from then on
        val events = semanticEvents { "blockquote" { tag("button") { "p" { +"x" } } } }

        // when
        val markdown = events.renderMarkdown()
        val reRendered = flowOf(markdown).parse().renderMarkdown()

        // then
        reRendered.divergenceFrom(markdown) sameAs """
            --- expected
            +++ actual
            @@
            -> <button>
            +> <button></button>
             >
             > x
             >
            -> </button>
            \ No newline at end of file
            +> \</button>
            \ No newline at end of file
        """.trimIndent()
        flowOf(reRendered).parse().renderMarkdown() sameAs reRendered
    }

    @Test
    fun `should separate a list inside a paragraph from the paragraph text`() = runTest {
        // given - a list interrupts a paragraph, so `Intro\n- a` re-parses as
        // a paragraph and a list, which renders with a blank line between
        assertFixpoint(
            semanticEvents {
                "p" {
                    +"Intro"
                    "ul" {
                        "li" { +"a" }
                        "li" { +"b" }
                    }
                    +"tail"
                }
            },
            """
                Intro
                
                - a
                - b
                
                tail
            """.trimIndent()
        )
    }

    @Test
    fun `should separate an ordered list inside a paragraph from the paragraph text`() = runTest {
        assertFixpoint(
            semanticEvents {
                "p" {
                    +"Intro"
                    "ol" { "li" { +"a" } }
                }
            },
            """
                Intro
                
                1. a
            """.trimIndent()
        )
    }

    @Test
    fun `should separate a heading inside a paragraph from the paragraph text`() = runTest {
        assertFixpoint(
            semanticEvents {
                "p" {
                    +"Intro"
                    "h2" { +"Title" }
                }
            },
            """
                Intro
                
                ## Title
            """.trimIndent()
        )
    }

    @Test
    fun `should separate a table inside a paragraph from the paragraph text`() = runTest {
        // given - a table never interrupts a paragraph: glued to `Intro` it
        // was paragraph text on re-parse
        assertFixpoint(
            semanticEvents {
                "p" {
                    +"Intro"
                    "table" { "tr" { "td" { +"x" } } }
                }
            },
            """
                Intro
                
                |  |
                | --- |
                | x |
            """.trimIndent()
        )
    }

    @Test
    fun `should separate a list inside a paragraph in a blockquote from the paragraph text`() = runTest {
        assertFixpoint(
            semanticEvents {
                "blockquote" {
                    "p" {
                        +"Intro"
                        "ul" { "li" { +"a" } }
                    }
                }
            },
            """
                > Intro
                >
                > - a
            """.trimIndent()
        )
    }

    @Test
    fun `should keep a heading after a list item's text tight`() = runTest {
        assertFixpoint(
            semanticEvents {
                "ul" {
                    "li" {
                        +"a"
                        "h2" { +"h" }
                    }
                }
            },
            """
                - a
                  ## h
            """.trimIndent()
        )
    }

    @Test
    fun `should write content directly in a table row as a cell of its own`() = runTest {
        assertFixpoint(
            semanticEvents {
                "table" {
                    "tr" {
                        +"Inbox"
                        "td" { +"A" }
                    }
                    "tr" {
                        +"Sent"
                        "td" { +"B" }
                    }
                }
            },
            """
                |  |  |
                | --- | --- |
                | Inbox | A |
                | Sent | B |
            """.trimIndent()
        )
    }

    @Test
    fun `should write content between and after the cells of a table row as cells of their own`() = runTest {
        assertFixpoint(
            semanticEvents {
                "table" {
                    "tr" {
                        "td" { +"A" }
                        +"Inbox "
                        tag("b") { +"new" }
                        "td" { +"B" }
                        +"end"
                    }
                    "tr" {
                        "td" { +"C" }
                        "td" { +"D" }
                        "td" { +"E" }
                        "td" { +"F" }
                    }
                }
            },
            """
                |  |  |  |  |
                | --- | --- | --- | --- |
                | A | Inbox <b>new</b> | B | end |
                | C | D | E | F |
            """.trimIndent()
        )
    }

    @Test
    fun `should pad a row shorter than the header`() = runTest {
        // given - the parser pads a short row to the header's column count
        assertFixpoint(
            semanticEvents {
                "table" {
                    "tr" {
                        "td" { +"A" }
                        "td" { +"B" }
                        "td" { +"C" }
                    }
                    "tr" { "td" { +"D" } }
                }
            },
            """
                |  |  |  |
                | --- | --- | --- |
                | A | B | C |
                | D |  |  |
            """.trimIndent()
        )
    }

}
