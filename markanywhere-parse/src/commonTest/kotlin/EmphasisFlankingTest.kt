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
import com.xemantic.kotlin.test.text.chunkedRandomly
import com.xemantic.markanywhere.flow.mergeAdjacentText
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.render.renderMarkdown
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * Emphasis flanking counts only ASCII punctuation — a deliberate divergence
 * from GFM 0.29, which also counts the Unicode categories `Pc`, `Pd`, `Ps`,
 * `Pe`, `Pi`, `Pf` and `Po` (issue #164). Under GFM's class the closers below
 * are not right-flanking, and since the parser opens a span eagerly, the span
 * would run to the end of the line instead of staying literal; the ASCII class
 * keeps the bold the author (or the LLM) meant.
 */
class EmphasisFlankingTest {

    @Test
    fun `DIVERGENCE - should close strong around CJK brackets between CJK text`() = runTest {
        // given
        val textFlow = "日本**「重要」**です".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"日本"
                "strong" { +"「重要」" }
                +"です"
            }
        }
        // GFM expected:
        /*
            <p>日本**「重要」**です</p>
         */
    }

    @Test
    fun `DIVERGENCE - should close strong ending in a CJK colon before CJK text`() = runTest {
        // given
        val textFlow = "**注意：**内容".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                "strong" { +"注意：" }
                +"内容"
            }
        }
        // GFM expected:
        /*
            <p>**注意：**内容</p>
         */
    }

    @Test
    fun `DIVERGENCE - should close strong around curly quotes before a word char`() = runTest {
        // given
        val textFlow = "He said **“Hi”**to me".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"He said "
                "strong" { +"“Hi”" }
                +"to me"
            }
        }
        // GFM expected:
        /*
            <p>He said **“Hi”**to me</p>
         */
    }

    @Test
    fun `DIVERGENCE - should open strong on a curly quote after a word char`() = runTest {
        // given
        val textFlow = "foo**“bar”**baz".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"foo"
                "strong" { +"“bar”" }
                +"baz"
            }
        }
        // GFM expected:
        /*
            <p>foo**“bar”**baz</p>
         */
    }

    @Test
    fun `DIVERGENCE - should open em on a guillemet after a word char`() = runTest {
        // given
        val textFlow = "a*«b»*c".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"a"
                "em" { +"«b»" }
                +"c"
            }
        }
        // GFM expected:
        /*
            <p>a*«b»*c</p>
         */
    }

    @Test
    fun `should not open strong on ASCII punctuation after a word char`() = runTest {
        // given
        val textFlow = "foo**:bar:**".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"foo**:bar:**" }
        }
    }

    @Test
    fun `should open strong on a currency symbol after a word char`() = runTest {
        // given
        val textFlow = "foo**€5**bar".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"foo"
                "strong" { +"€5" }
                +"bar"
            }
        }
    }

    // --- #221: a run right after a `!` (held for an image `![`) ---
    // `!` is ASCII punctuation, so a `*` between it and punctuation (`\`, `[`)
    // is left-flanking; the flanking check must see the `!`, not the char
    // before it.

    @Test
    fun `should open em between an exclamation mark and an escape`() = runTest {
        // given
        val textFlow = """New!*\\d*""".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"New!"
                "em" { +"\\d" }
            }
        }
    }

    @Test
    fun `should round-trip em starting with a backslash after an exclamation mark`() = runTest {
        // given
        val events = semanticEvents {
            "p" {
                +"New!"
                "em" { +"\\d" }
            }
        }

        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs """New!*\\d*"""
        flowOf(once).parse().mergeAdjacentText() sameAs events
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should open em between an exclamation mark and a link`() = runTest {
        // given
        val textFlow = "x!*[y](u)*".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"x!"
                "em" { "a"("href" to "u") { +"y" } }
            }
        }
    }

    @Test
    fun `should open strong between an exclamation mark and a link`() = runTest {
        // given
        val textFlow = "x!**[y](u)**".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"x!"
                "strong" { "a"("href" to "u") { +"y" } }
            }
        }
    }

    @Test
    fun `should round-trip strong around a link after an exclamation mark`() = runTest {
        // given
        val events = semanticEvents {
            "p" {
                +"x!"
                "strong" { "a"("href" to "u") { +"y" } }
            }
        }

        // when
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs "x!**[y](u)**"
        flowOf(once).parse().mergeAdjacentText() sameAs events
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `should open em between a dollar sign and a link`() = runTest {
        // given
        val textFlow = "x$*[y](u)*".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"x$"
                "em" { "a"("href" to "u") { +"y" } }
            }
        }
    }

    // The `!` (or `$`, `=`, …) counts for the opening side only: a closer
    // between it and a word char still closes the span its opener already
    // emitted, or the span would run to the end of the line (see #164).

    @Test
    fun `should close strong after an exclamation mark before a word char`() = runTest {
        // given
        val textFlow = "**Hi!**there".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                "strong" { +"Hi!" }
                +"there"
            }
        }
    }

    @Test
    fun `should close em after an exclamation mark before a word char`() = runTest {
        // given
        val textFlow = "*foo!*bar".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                "em" { +"foo!" }
                +"bar"
            }
        }
    }

    @Test
    fun `should close strong after an equals sign before a word char`() = runTest {
        // given
        val textFlow = "**x=**y".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                "strong" { +"x=" }
                +"y"
            }
        }
    }

    @Test
    fun `should close strong after a dollar sign before a word char`() = runTest {
        // given
        val textFlow = "**US$**5".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                "strong" { +"US$" }
                +"5"
            }
        }
    }

    // Only a `*` run reads the buffered char as its previous one: an
    // intraword `_` after one stays literal, as in GFM.

    @Test
    fun `should keep an underscore after an equals sign intraword literal`() = runTest {
        // given
        val textFlow = "a=_b".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"a=_b" }
        }
    }

    @Test
    fun `should keep an underscore after an exclamation mark intraword literal`() = runTest {
        // given
        val textFlow = "foo!_bar".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"foo!_bar" }
        }
    }

    @Test
    fun `should keep underscores after an exclamation mark intraword literal`() = runTest {
        // given
        val textFlow = "x!_y_z".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"x!_y_z" }
        }
    }

    @Test
    fun `should keep an underscore after an equals sign before a word literal`() = runTest {
        // given
        val textFlow = "snake=_case and more".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" { +"snake=_case and more" }
        }
    }

    // GFM keeps an unclosed `*` literal (`<p>Hi!*.</p>`); the parser opens it
    // eagerly, so it closes at the line end — the eager-open divergence.
    @Test
    fun `DIVERGENCE - should open emphasis eagerly after an exclamation mark before punctuation`() = runTest {
        // given
        val textFlow = "Hi!*.".chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "p" {
                +"Hi!"
                "em" { +"." }
            }
        }
    }

}
