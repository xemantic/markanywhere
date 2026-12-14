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

import com.xemantic.kotlin.core.text.unaryPlus
import com.xemantic.kotlin.test.sameAs
import com.xemantic.kotlin.test.text.chunkedRandomly
import com.xemantic.markanywhere.flow.mergeAdjacentText
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.kotlin.test.sameAsHtml
import com.xemantic.markanywhere.render.renderHtml
import com.xemantic.markanywhere.render.renderMarkdown
import com.xemantic.markanywhere.test.divergenceFrom
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * The rest of a fenced code block's info string (GFM §4.5), after the
 * language word, is preserved verbatim as the `data-info` attribute of the
 * `code` mark (issue #222), so a transform can read it and the Markdown
 * renderer can write it back.
 */
class FencedCodeInfoStringTest {

    @Test
    fun `should keep the info string after the language as data-info`() = runTest {
        // given
        val textFlow = buildString {
            +"```kotlin title=\"Hello.kt\"\n"
            +"fun main() {}\n"
            +"```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"(
                    "class" to "language-kotlin",
                    "data-info" to "title=\"Hello.kt\""
                ) {
                    +"fun main() {}\n"
                }
            }
        }
    }

    @Test
    fun `should trim the whitespace around the rest of the info string`() = runTest {
        // given
        val textFlow = buildString {
            +"~~~ \tkotlin \t a  b \t\n"
            +"x\n"
            +"~~~\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin", "data-info" to "a  b") {
                    +"x\n"
                }
            }
        }
    }

    @Test
    fun `should decode entities and backslash escapes in the rest of the info string`() = runTest {
        // given
        val textFlow = buildString {
            +"```kotlin a&amp;b \\*c\n"
            +"x\n"
            +"```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin", "data-info" to "a&b *c") {
                    +"x\n"
                }
            }
        }
    }

    @Test
    fun `should not add data-info for a single-word info string`() = runTest {
        // given
        val textFlow = buildString {
            +"```kotlin  \n"
            +"x\n"
            +"```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin") {
                    +"x\n"
                }
            }
        }
    }

    @Test
    fun `should keep data-info on a fence opening a list item`() = runTest {
        // given
        val textFlow = buildString {
            +"- ```kotlin title=\"Hello.kt\"\n"
            +"  x\n"
            +"  ```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "ul" {
                "li" {
                    "pre" {
                        "code"(
                            "class" to "language-kotlin",
                            "data-info" to "title=\"Hello.kt\""
                        ) {
                            +"x\n"
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should keep data-info on a fence later in a list item`() = runTest {
        // given
        val textFlow = buildString {
            +"- a\n"
            +"\n"
            +"  ```kotlin title=\"Hello.kt\"\n"
            +"  x\n"
            +"  ```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "ul" {
                "li" {
                    "p" { +"a" }
                    "pre" {
                        "code"(
                            "class" to "language-kotlin",
                            "data-info" to "title=\"Hello.kt\""
                        ) {
                            +"x\n"
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `should keep data-info on a fence in a blockquote`() = runTest {
        // given
        val textFlow = buildString {
            +"> ```kotlin title=\"Hello.kt\"\n"
            +"> x\n"
            +"> ```\n"
        }.chunkedRandomly().asFlow()

        // when
        val parsed = textFlow.parse()

        // then
        parsed.mergeAdjacentText() sameAs semanticEvents {
            "blockquote" {
                "pre" {
                    "code"(
                        "class" to "language-kotlin",
                        "data-info" to "title=\"Hello.kt\""
                    ) {
                        +"x\n"
                    }
                }
            }
        }
    }

    @Test
    fun `should render data-info as an attribute of the HTML code element`() = runTest {
        // given
        val markdown = buildString {
            +"```kotlin title=\"Hello.kt\"\n"
            +"x\n"
            +"```"
        }

        // when
        val html = flowOf(markdown).parse().renderHtml()

        // then
        html sameAsHtml """
            <pre>
            <code class="language-kotlin" data-info="title=&quot;Hello.kt&quot;">x
            </code>
            </pre>
        """.trimIndent()
    }

    @Test
    fun `should round-trip the info string through parse and render`() = runTest {
        // given
        val markdown = buildString {
            +"```kotlin title=\"Hello.kt\" {1,3}\n"
            +"x\n"
            +"```"
        }

        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()

        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip the info string of a fence in a list item`() = runTest {
        // given
        val markdown = buildString {
            +"- ```kotlin title=\"Hello.kt\"\n"
            +"  x\n"
            +"  ```"
        }

        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()

        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip the info string of a fence in a blockquote`() = runTest {
        // given
        val markdown = buildString {
            +"> ```kotlin title=\"Hello.kt\"\n"
            +"> x\n"
            +"> ```"
        }

        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()

        // then
        rendered sameAs markdown
    }

    @Test
    fun `should round-trip entities and escapes in the info string`() = runTest {
        // given
        val markdown = buildString {
            +"```kotlin a\\&amp;b \\\\* c&d \\`\n"
            +"x\n"
            +"```"
        }.replace("```", "~~~")

        // when
        val once = flowOf(markdown).parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()

        // then
        twice sameAs once
        flowOf(once).parse().mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin", "data-info" to "a&amp;b \\* c&d `") {
                    +"x\n"
                }
            }
        }
    }

    @Test
    fun `should round-trip an info string containing a backtick with a tilde fence`() = runTest {
        // given
        val markdown = buildString {
            +"~~~ kotlin a`b\n"
            +"x\n"
            +"~~~"
        }

        // when
        val once = flowOf(markdown).parse().renderMarkdown()

        // then
        once sameAs buildString {
            +"~~~~kotlin a`b\n"
            +"x\n"
            +"~~~~"
        }
        flowOf(once).parse().renderMarkdown() sameAs once
    }

    @Test
    fun `should keep a tilde fence closed past a three-tilde line in its content`() = runTest {
        // given — a backtick in the info string needs a tilde fence, and the
        //   streamed content cannot size it, so the renderer writes four tildes
        val markdown = buildString {
            +"~~~~js a`b\n"
            +"~~~\n"
            +"~~~~"
        }

        // when
        val once = flowOf(markdown).parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs markdown
        twice sameAs once
        thrice sameAs twice
    }

    @Test
    fun `DIVERGENCE - should close a tilde fence early on a four-tilde line in its content`() = runTest {
        // given — the renderer streams code content, so it cannot lengthen the
        //   fence past a closer-shaped line it has not seen yet
        val markdown = buildString {
            +"~~~~~js a`b\n"
            +"~~~~\n"
            +"~~~~~"
        }

        // when
        val rendered = flowOf(markdown).parse().renderMarkdown()

        // then
        rendered.divergenceFrom(markdown) sameAs """
            --- expected
            +++ actual
            @@
            -~~~~~js a`b
            +~~~~js a`b
             ~~~~
            -~~~~~
            \ No newline at end of file
            +~~~~
            \ No newline at end of file
        """.trimIndent()
    }

    @Test
    fun `should keep a language starting with a tilde apart from a tilde fence`() = runTest {
        // given — the backtick in the info string selects a tilde fence, which
        //   would absorb the language's leading tilde without a space between
        //   them (a language starting with a backtick never meets a backtick
        //   fence: the backtick selects the tilde fence)
        val markdown = buildString {
            +"~~~ ~a ` b\n"
            +"x\n"
            +"~~~"
        }

        // when
        val once = flowOf(markdown).parse().renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()

        // then
        once sameAs buildString {
            +"~~~~ ~a ` b\n"
            +"x\n"
            +"~~~~"
        }
        twice sameAs once
        thrice sameAs twice
        flowOf(once).parse().mergeAdjacentText() sameAs semanticEvents {
            "pre" {
                "code"("class" to "language-~a", "data-info" to "` b") {
                    +"x\n"
                }
            }
        }
    }

}
