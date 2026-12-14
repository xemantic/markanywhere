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
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * The parser closes every inline span at a line end (see CLAUDE.md "Inline
 * state cannot span line breaks"), so nothing inside an emphasis span — a
 * delimiter span or one the renderer wrote as a raw tag — may end the line:
 * the rest of the span, and its closer, would land on the next line, where a
 * toggling closer (`^`, `~~`, `==`) opens a span the source never had
 * (issue #214). Each test renders, re-parses and re-renders three times.
 */
class LineBreakInEmphasisRoundTripTest {

    // Renders [events], then re-parses and re-renders the result twice.
    private suspend fun renderThreeTimes(
        events: Flow<SemanticEvent>
    ): List<String> {
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()
        return listOf(once, twice, thrice)
    }

    @Test
    fun `should write a hard break inside a superscript as an inline tag`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x "; "sup" { +"a"; "br" {}; +"b" }; +" y" } }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)
        val parsed = flowOf(once).parse()

        // then
        once sameAs "x ^a<br>b^ y"
        twice sameAs once
        thrice sameAs twice
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"x "; "sup" { +"a"; tag("br") {}; +"b" }; +" y" }
        }
    }

    @Test
    fun `should write a hard break inside any delimiter span as an inline tag`() = runTest {
        for ((name, delimiter) in listOf(
            "em" to "*", "strong" to "**", "del" to "~~", "mark" to "=="
        )) {
            // given
            val events = semanticEvents { "p" { +"x "; name { +"a"; "br" {}; +"b" }; +" y" } }

            // when
            val (once, twice, thrice) = renderThreeTimes(events)

            // then
            once sameAs "x ${delimiter}a<br>b$delimiter y"
            twice sameAs once
            thrice sameAs twice
        }
    }

    @Test
    fun `should write a soft break inside a superscript as a space`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x "; "sup" { +"a\nb" }; +" y" } }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "x ^a b^ y"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should write a hard break inside a span nested in a span as an inline tag`() = runTest {
        // given
        val events = semanticEvents { "p" { "strong" { +"a "; "sup" { +"b"; "br" {}; +"c" } } } }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "**a ^b<br>c^**"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should drop the source newline after a hard break inside a raw b tag`() = runTest {
        // given
        val events = semanticEvents { "p" { tag("b") { +"a"; "br" {}; +"\n"; +"b" } } }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<b>a<br>b</b>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should keep emphasis written as a raw tag open across a link in a type-7 html block`() = runTest {
        // given — in a type-7 HTML block a soft break is raw text, so the line
        // ends inside the em; the link after it is inline, not a block
        val events = semanticEvents {
            tag("x-card") { +"\nx"; "em" { +":a\n"; "a"("href" to "u") { +"y" }; +"c" } }
        }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<x-card>\nx<em>:a\n[y](u)c</em></x-card>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should write a hard break at a line start inside a span in a type-7 html block as Markdown`() = runTest {
        // given — in a type-7 HTML block a line break is raw text, so a hard
        // break there stays a Markdown one, as before #214
        val events = semanticEvents {
            tag("x-card") { +"\nx "; "em" { +"a\n"; "br" {}; +"c" } }
        }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<x-card>\nx *a\n  c*</x-card>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should write a hard break at a line start inside raw emphasis in a type-7 html block as Markdown`() = runTest {
        // given
        val events = semanticEvents {
            tag("x-card") { +"\nx"; "em" { +":a\n"; "br" {}; +"c" } }
        }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<x-card>\nx<em>:a\n  c</em></x-card>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should write a hard break at a line start inside a span in a type-6 html block as Markdown`() = runTest {
        // given — up to its first blank line a type-6 HTML block is raw text
        val events = semanticEvents {
            tag("div") { +"\nx "; "em" { +"a\n"; "br" {}; +"c" } }
        }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<div>\nx *a\n  c*\n</div>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should write a hard break at a line start inside raw emphasis in a type-6 html block as Markdown`() = runTest {
        // given
        val events = semanticEvents {
            tag("div") { +"\nx"; "em" { +":a\n"; "br" {}; +"c" } }
        }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "<div>\nx<em>:a\n  c</em>\n</div>"
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should nest strong in em in strong opening after a word char transparently`() = runTest {
        // given
        val events = semanticEvents { "p" { +"x"; "strong" { "em" { "strong" { +"y" } } }; +" z" } }

        // when
        val (once, twice, thrice) = renderThreeTimes(events)

        // then
        once sameAs "x***y*** z"
        twice sameAs once
        thrice sameAs twice
    }

}
