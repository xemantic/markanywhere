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
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.render.renderMarkdown
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * Shapes at the end of a line or a block that the renderer has to write so
 * that they re-parse as the same structure (issue #209): a backslash before
 * a soft break, a `#` run ending heading text, the paragraphs of a list item,
 * an empty blockquote. Each test renders three times through the parser and
 * checks the rendering is a fixpoint.
 */
class LineEndEscapeRoundTripTest {

    // Renders [events], then twice more through the parser.
    private suspend fun renderThreeTimes(
        events: Flow<SemanticEvent>
    ): List<String> {
        val once = events.renderMarkdown()
        val twice = flowOf(once).parse().renderMarkdown()
        val thrice = flowOf(twice).parse().renderMarkdown()
        return listOf(once, twice, thrice)
    }

    // The first rendering is [expected], and the later ones change nothing.
    private fun List<String>.assertFixpoint(expected: String) {
        this[0] sameAs expected
        this[1] sameAs this[0]
        this[2] sameAs this[1]
    }

    @Test
    fun `should escape a backslash before a soft break in a list item`() = runTest {
        // given
        val events = semanticEvents {
            "ul" { "li" { "p" { +"foo\\"; +"\n"; +"bar" } } }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint("- foo\\\\\n  bar")
    }

    @Test
    fun `should escape a backslash ending the text of an inline raw tag`() = runTest {
        // given
        val events = semanticEvents {
            "p" { tag("b") { +"\\" } }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint("<b>\\\\</b>")
    }

    @Test
    fun `should escape a hash run ending heading text`() = runTest {
        // given
        val events = semanticEvents {
            "h3" { +"foo ###" }
            "h3" { +"#" }
            "h3" { "em" { +"a" }; +" ##" }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """
                ### foo \###

                ### \#

                ### *a* \##
            """.trimIndent()
        )
    }

    @Test
    fun `should keep a hash run ending a heading in a raw section in a list item verbatim`() = runTest {
        // given — an html block in a list item is read back raw
        val events = semanticEvents {
            "ul" {
                "li" {
                    tag("section") { "h3" { +"Issue #" } }
                }
            }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """

                - <section>

                  ### Issue #

                  </section>
            """.trimIndent()
        )
    }

    @Test
    fun `should keep a hash run ending a heading in a raw div in a list item verbatim`() = runTest {
        // given
        val events = semanticEvents {
            "ul" {
                "li" {
                    tag("div") { "h3" { +"Issue #" } }
                }
            }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then — the blank line after the opening tag is lost on re-parse,
        // as on main; the heading text stays verbatim throughout
        renderings[0] sameAs """
            - <div>

              ### Issue #
              </div>
        """.trimIndent()
        renderings[1] sameAs """
            - <div>
              ### Issue #
              </div>
        """.trimIndent()
        renderings[2] sameAs renderings[1]
    }

    @Test
    fun `should keep a hash run ending a heading in custom markup verbatim`() = runTest {
        // given
        val events = semanticEvents {
            tag("x:think") { "h3" { +"Issue #" } }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then — the custom markup's lines collapse pass by pass, as on main;
        // the heading text stays verbatim throughout
        renderings[0] sameAs """
            <x:think>

            ### Issue #
            </x:think>
        """.trimIndent()
        renderings[1] sameAs """
            <x:think>
            ### Issue #
            </x:think>
        """.trimIndent()
        renderings[2] sameAs "<x:think>### Issue #</x:think>"
    }

    @Test
    fun `should separate two paragraphs in a list item`() = runTest {
        // given
        val events = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"a\\" }
                    "p" { +"b" }
                }
            }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """
                - a\\

                  b
            """.trimIndent()
        )
    }

    @Test
    fun `should separate a paragraph after a nested list in a list item`() = runTest {
        // given
        val events = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"x" }
                    "ul" { "li" { "p" { +"y" } } }
                    "p" { +"z" }
                }
            }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """
                - x
                  - y

                  z
            """.trimIndent()
        )
    }

    @Test
    fun `should render an empty blockquote in a list item as a bare marker`() = runTest {
        // given
        val events = semanticEvents {
            "ul" {
                "li" {
                    "blockquote" {}
                    "p" { +"b" }
                }
            }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """
                - >

                  b
            """.trimIndent()
        )
    }

    @Test
    fun `should render an empty blockquote as a bare marker`() = runTest {
        // given
        val events = semanticEvents {
            "p" { +"a" }
            "blockquote" {}
            "p" { +"b" }
        }

        // when
        val renderings = renderThreeTimes(events)

        // then
        renderings.assertFixpoint(
            """
                a

                >

                b
            """.trimIndent()
        )
    }

}
