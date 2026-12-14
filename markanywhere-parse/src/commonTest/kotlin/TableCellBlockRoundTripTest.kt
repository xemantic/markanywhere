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

}
