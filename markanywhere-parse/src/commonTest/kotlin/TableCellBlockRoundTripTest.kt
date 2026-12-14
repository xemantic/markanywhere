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
import com.xemantic.markanywhere.flow.SemanticEventScope
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.render.renderMarkdown
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * The block children of a table cell are written inline, separated by `<br>`,
 * with list item markers kept as text (issue #219). The markers re-parse as
 * text, not as a list, so the requirement is a fixpoint: every later render
 * equals the first — a marker the renderer wrote must not be escaped on the
 * next pass, and literal text that looks like one must not change either.
 */
class TableCellBlockRoundTripTest {

    private fun tableWithCell(
        cell: suspend SemanticEventScope.() -> Unit
    ) = semanticEvents {
        "table" {
            "thead" { "tr" { "th" { +"A" }; "th" { +"B" } } }
            "tbody" { "tr" { "td" { cell() }; "td" { +"z" } } }
        }
    }

    private fun cellRow(cell: String) = """
        | A | B |
        | --- | --- |
        | $cell | z |
    """.trimIndent()

    // Renders [cell] in a table, then parses and renders the result twice.
    private suspend fun assertCellFixpoint(
        expectedCell: String,
        cell: suspend SemanticEventScope.() -> Unit
    ) {
        // when
        val once = tableWithCell(cell).renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs cellRow(expectedCell)
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should round-trip paragraphs in a table cell`() = runTest {
        assertCellFixpoint("a<br>b") { "p" { +"a" }; "p" { +"b" } }
    }

    @Test
    fun `should round-trip emphasis across paragraphs in a table cell`() = runTest {
        assertCellFixpoint("**Titel**<br>Text") {
            "p" { "strong" { +"Titel" } }
            "p" { +"Text" }
        }
        assertCellFixpoint("*a*<br>*b*") { "p" { "em" { +"a" } }; "p" { "em" { +"b" } } }
    }

    @Test
    fun `should round-trip a bullet list in a table cell`() = runTest {
        assertCellFixpoint("- x<br>- y") { "ul" { "li" { +"x" }; "li" { +"y" } } }
    }

    @Test
    fun `should round-trip an ordered list in a table cell`() = runTest {
        assertCellFixpoint("1. erste<br>2. zweite") {
            "ol" { "li" { +"erste" }; "li" { +"zweite" } }
        }
        assertCellFixpoint("3. 10<br>4. 20") {
            "ol"("start" to "3") { "li" { +"10" }; "li" { +"20" } }
        }
    }

    @Test
    fun `should round-trip a nested list in a table cell`() = runTest {
        assertCellFixpoint("- x<br>1. n<br>- y") {
            "ul" {
                "li" { "p" { +"x" }; "ol" { "li" { +"n" } } }
                "li" { +"y" }
            }
        }
    }

    @Test
    fun `should round-trip list items starting with syntax in a table cell`() = runTest {
        assertCellFixpoint("""- \*x<br>- 1. y<br>- - z""") {
            "ul" { "li" { +"*x" }; "li" { +"1. y" }; "li" { +"- z" } }
        }
    }

    @Test
    fun `should round-trip literal block markers in a table cell`() = runTest {
        assertCellFixpoint("- x<br># y<br>> q<br>1) z<br>---") {
            "p" { +"- x" }; "p" { +"# y" }; "p" { +"> q" }; "p" { +"1) z" }; "p" { +"---" }
        }
    }

    @Test
    fun `should round-trip a literal br tag in a table cell`() = runTest {
        assertCellFixpoint("""a\<br>b""") { "p" { +"a<br>b" } }
    }

    @Test
    fun `should round-trip a line break in a table cell`() = runTest {
        assertCellFixpoint("a<br>b") { +"a"; "br" { }; +"b" }
    }

    @Test
    fun `should round-trip other blocks in a table cell`() = runTest {
        assertCellFixpoint("H<br>q<br>`c d`<br>a\\|b") {
            "h2" { +"H" }
            "blockquote" { "p" { +"q" } }
            "hr" { }
            "pre" { "code" { +"c\nd" } }
            "p" { +"a|b" }
        }
    }

    @Test
    fun `should round-trip paragraphs inside a link in a table cell`() = runTest {
        assertCellFixpoint("[l<br>m](u)") { "a"("href" to "u") { "p" { +"l" }; "p" { +"m" } } }
    }

    @Test
    fun `should round-trip code with line breaks in a table cell`() = runTest {
        assertCellFixpoint("`a b`") { "code" { +"a\nb" } }
        assertCellFixpoint("`x = 1 `") { "pre" { "code" { +"x = 1\n" } } }
        assertCellFixpoint("``` `a`` b ```") { "code" { +"`a``\nb" } }
    }

    @Test
    fun `should pad code in a table cell for the line breaks it writes as spaces`() = runTest {
        // given — the padding is chosen for ` a `, as in a paragraph; the
        // code span then re-parses as a paragraph's does, see the N=1 strip
        // rule divergence of the parser
        val events = tableWithCell { "code" { +" a\n" } }

        // when
        val markdown = events.renderMarkdown()

        // then
        markdown sameAs cellRow("`  a  `")
    }

    @Test
    fun `should round-trip emphasis starting with a line break in a table cell`() = runTest {
        assertCellFixpoint("x<em><br>y</em>") { +"x"; "em" { "br" { }; +"y" } }
    }

    @Test
    fun `should round-trip a character reference split by a block boundary in a table cell`() = runTest {
        assertCellFixpoint("a&<br>lt;") { "p" { +"a&" }; "p" { +"lt;" } }
    }

    @Test
    fun `should count a line break next to a block boundary once in a table cell`() = runTest {
        assertCellFixpoint("a<br>b") { "p" { +"a"; "br" { } }; "p" { +"b" } }
        assertCellFixpoint("a<br>- x") { +"a"; "br" { }; "ul" { "li" { +"x" } } }
        assertCellFixpoint("a<br><br>b") { +"a"; "br" { }; "br" { }; +"b" }
    }

    @Test
    fun `should not write a line break at the edges of a table cell`() = runTest {
        assertCellFixpoint("a") { "br" { }; "p" { +"a"; "br" { } } }
    }

    @Test
    fun `should write only the marker of the nested item of an item holding a nested list`() = runTest {
        assertCellFixpoint("- x") { "ul" { "li" { "ul" { "li" { +"x" } } } } }
    }

    @Test
    fun `should round-trip a table with block cells in a list item`() = runTest {
        // given
        val events = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"item" }
                    "table" {
                        "thead" { "tr" { "th" { +"A" } } }
                        "tbody" { "tr" { "td" { "p" { +"a" }; "p" { +"b" } } } }
                    }
                }
            }
        }

        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs """
            - item

              | A |
              | --- |
              | a<br>b |
        """.trimIndent()
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should keep holding a text across an empty text in a table cell`() = runTest {
        assertCellFixpoint("a&<br>b") { "p" { +"a&" }; text(""); "p" { +"b" } }
    }

    @Test
    fun `should drop the marker of an empty list item in a table cell`() = runTest {
        assertCellFixpoint("x") { "ul" { "li" { } }; "p" { +"x" } }
    }

    @Test
    fun `should write a line break in code in a table cell as a space`() = runTest {
        assertCellFixpoint("`a b`") { "code" { +"a"; "br" { }; +"b" } }
    }

}
