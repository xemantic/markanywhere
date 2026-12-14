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

package com.xemantic.markanywhere.render

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.sameAs
import com.xemantic.kotlin.test.sameAsMarkdown
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.flow.semanticEvents
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class MarkdownRenderingTest {

    // Basics

    @Test
    fun `should render empty flow as empty string`() = runTest {
        // given
        val flow = semanticEvents { }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs ""
    }

    @Test
    fun `should render bare text without surrounding block`() = runTest {
        // given
        val flow = semanticEvents { +"Hello World" }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Hello World"
    }

    @Test
    fun `should render a single paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Hello World" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Hello World"
    }

    @Test
    fun `should separate sibling paragraphs with a blank line`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"First paragraph." }
            "p" { +"Second paragraph." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            First paragraph.

            Second paragraph.
        """.trimIndent()
    }

    @Test
    fun `should suppress a single trailing newline at end of stream`() = runTest {
        // given — text ending in a newline. The renderer holds at most one
        // pending `\n` and drops it on completion, so the stream never ends
        // with a trailing newline (guards flushDeferringTrailingNewline).
        val flow = semanticEvents { +"Hello\n" }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Hello"
    }

    @Test
    fun `should preserve interior newlines and suppress only the trailing one`() = runTest {
        // given — only the final newline is suppressed; newlines between
        // content are emitted untouched.
        val flow = semanticEvents { +"a\nb\n" }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a\nb"
    }

    @Test
    fun `should suppress only one of several trailing newlines`() = runTest {
        // given — the renderer defers a single newline, so trailing blank lines
        // collapse by exactly one: `a\n\n` becomes `a\n`, not `a`.
        val flow = semanticEvents { +"a\n\n" }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a\n"
    }

    // Headings

    @Test
    fun `should render all heading levels`() = runTest {
        // given
        val flow = semanticEvents {
            "h1" { +"H1" }
            "h2" { +"H2" }
            "h3" { +"H3" }
            "h4" { +"H4" }
            "h5" { +"H5" }
            "h6" { +"H6" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            # H1

            ## H2

            ### H3

            #### H4

            ##### H5

            ###### H6
        """.trimIndent()
    }

    @Test
    fun `should render heading followed by paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "h1" { +"Title" }
            "p" { +"Body." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            # Title

            Body.
        """.trimIndent()
    }

    @Test
    fun `should render empty heading without a trailing space`() = runTest {
        // given — the parser emits an empty ATX heading (`#`) as `h1 {}` with
        // no content (see MarkanywhereParserTest
        // `should treat bare hash lines as empty ATX headings`). The renderer
        // must emit a bare `#`, not a dangling `# ` with trailing whitespace.
        val flow = semanticEvents {
            "h1" {}
            "p" { +"after" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            #

            after
        """.trimIndent()
    }

    @Test
    fun `should render heading with inline formatting`() = runTest {
        // given — headings carry inline content too (code, links, emphasis),
        // not just plain text; the `#` prefix precedes the rendered inline run.
        val flow = semanticEvents {
            "h2" {
                +"Use "
                "code" { +"git" }
                +" — see "
                "a"("href" to "/docs") { +"docs" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "## Use `git` — see [docs](/docs)"
    }

    // Inline formatting

    @Test
    fun `should render strong emphasis`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"This is "
                "strong" { +"bold" }
                +" text."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "This is **bold** text."
    }

    @Test
    fun `should collapse strong nested in strong into one span`() = runTest {
        // given — `<b><strong>x</strong></b>` once simplified: `****x****` would
        // not re-parse as nested strong, and the inner span adds nothing visible
        val flow = semanticEvents {
            "p" { "strong" { +"a "; "strong" { +"x" }; +" b" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a x b**"
    }

    @Test
    fun `should collapse emphasis nested in emphasis across another span`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { "em" { +"a "; "strong" { +"b "; "em" { +"c" } }; +" d" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "*a **b c** d*"
    }

    @Test
    fun `should merge adjacent strong spans`() = runTest {
        // given — `<b>a</b><b>b</b>`: `**a****b**` would not re-parse as two spans
        val flow = semanticEvents {
            "p" { "strong" { +"a" }; "strong" { +"b" }; +" c" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**ab** c"
    }

    @Test
    fun `should merge adjacent emphasis spans at the end of a paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { "em" { +"a" }; "em" { +"b" } }
            "p" { +"next" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            *ab*
            
            next
        """.trimIndent()
    }

    @Test
    fun `should not merge adjacent spans of different kinds`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "del" { +"a" }; "mark" { +"b" } }
        }.renderMarkdown()

        // then
        markdown sameAs "~~a~~==b=="
    }

    @Test
    fun `should keep adjacent superscripts separate`() = runTest {
        // given — a run of citations: abutting `^` runs re-parse unambiguously
        val flow = semanticEvents {
            "p" { +"claim"; "sup" { +"1" }; "sup" { +"2" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "claim^1^^2^"
    }

    @Test
    fun `should close a trailing emphasis span at the end of the stream`() = runTest {
        // when
        val markdown = semanticEvents {
            "strong" { +"a" }
        }.renderMarkdown()

        // then
        markdown sameAs "**a**"
    }

    @Test
    fun `should not collapse a span nested in the same span across a block`() = runTest {
        // given — the outer `**` belongs to another block, so the inner span is
        // the only one around `y` in its paragraph
        val flow = semanticEvents {
            "strong" { "p" { +"x "; "strong" { +"y" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        assert("x **y**" in markdown)
    }

    @Test
    fun `should write a held closer before the spaces deferred inside the span`() = runTest {
        // given — `**a **c` would not re-parse: the closer follows a space
        val flow = semanticEvents {
            "p" { "strong" { +"a " }; +"c" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a** c"
    }

    @Test
    fun `should encode the first char after a closer that ends in punctuation`() = runTest {
        // given — in `**Price:**5` the closer sits between punctuation and a
        // digit, so it is not right-flanking and does not re-parse as a closer;
        // a character reference keeps the closer followed by punctuation (`&`)
        val flow = semanticEvents {
            "p" { "strong" { +"Price:" }; +"5 EUR" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**Price:**&#53; EUR"
    }

    @Test
    fun `should encode a non-ASCII punctuation char after a closer that ends in punctuation`() = runTest {
        // given — the parser counts only ASCII punctuation for flanking, so in
        // `**Price:**€5` the `€` is not punctuation to it and the closer does
        // not re-parse as one (issue #93)
        val flow = semanticEvents {
            "p" { "strong" { +"Price:" }; +"€5" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**Price:**&#8364;5"
    }

    @Test
    fun `should not encode the char after a closer that ends in non-ASCII punctuation`() = runTest {
        // given — a closing `”` is not punctuation to the parser, so the closer
        // after it is right-flanking whatever follows
        val flow = semanticEvents {
            "p" { "strong" { +"“x”" }; +"y" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**“x”**y"
    }

    @Test
    fun `should write a no-break space ending a span after the closer`() = runTest {
        // given — `**Price: **5` with a no-break space before the closer would
        // not re-parse: a closer after Unicode whitespace is not right-flanking
        val flow = semanticEvents {
            "p" { "strong" { +"Price:\u00A0" }; +"5" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**Price:**\u00A05"
    }

    @Test
    fun `should write a tab ending a span after the closer`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "em" { +"a\t" }; +"b" }
        }.renderMarkdown()

        // then
        markdown sameAs "*a*\tb"
    }

    @Test
    fun `should keep a no-break space ending a span at the paragraph end`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "strong" { +"a\u00A0" } }
        }.renderMarkdown()

        // then
        markdown sameAs "**a**\u00A0"
    }

    @Test
    fun `should not turn spaces held after a no-break space into a hard break`() = runTest {
        // given — `a\u00A0  ` + soft break would write two spaces before the
        // newline, which re-parse as a hard break
        val flow = semanticEvents {
            "p" { "strong" { +"a\u00A0  " }; +"\nb" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**\u00A0\nb"
    }

    @Test
    fun `should keep a no-break space standing alone between two spans`() = runTest {
        // given — dropping it would make the closer and the opener abut
        val flow = semanticEvents {
            "p" { "em" { +"a" }; +"\u00A0"; "strong" { +"b" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "*a*\u00A0**b**"
    }

    @Test
    fun `should write a no-break space ending a span nested in the same span after the closer`() = runTest {
        // given — the inner span is transparent, the outer one's closer counts
        val flow = semanticEvents {
            "p" { "strong" { "strong" { +"a\u00A0" } }; +"5" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**\u00A05"
    }

    @Test
    fun `should not encode the char after a closer that ends in a word char`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" { "strong" { +"Price" }; +":5" }
        }.renderMarkdown()

        // then
        markdown sameAs "**Price**:5"
    }

    @Test
    fun `should open a span right after a closer of the same delimiter as a tag`() = runTest {
        // given — `**a*****b***` would not re-parse: the closer of the first
        // strong and the openers of em + strong form one five-asterisk run
        val flow = semanticEvents {
            "p" { "strong" { +"a" }; "em" { "strong" { +"b" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**<em>**b**</em>"
    }

    @Test
    fun `should open a span at the start of a link label after a closer as Markdown`() = runTest {
        // given — the `[` is written between the closer and the opener, so the
        // two never form one run
        val flow = semanticEvents {
            "p" { "strong" { +"Price:" }; "a"("href" to "u") { "strong" { +"5" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**Price:**[**5**](u)"
    }

    @Test
    fun `should open a span at the start of inline code after a closer as Markdown`() = runTest {
        // given — the opening backtick is written between the closer and the opener;
        // emphasis inside a code span is lossy (it re-parses as literal text), so this
        // pins only that the label opener no longer forces a raw tag, as without a closer
        val flow = semanticEvents {
            "p" { "em" { +"a" }; "code" { "em" { +"b" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "*a*`*b*`"
    }

    @Test
    fun `should merge a span reopened right after it closed into a nested span of the same kind`() = runTest {
        // given — the merge restores the outer frame, so the inner span is nested
        // in it and writes no delimiters of its own
        val flow = semanticEvents {
            "p" { "strong" { +"x" }; "strong" { +"y"; "strong" { +"z" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**xyz**"
    }

    @Test
    fun `should merge a span holding a nested span of the same kind into the span reopened after it`() = runTest {
        // given — the inner span closes without a delimiter, the outer one is
        // held and merges with the next
        val flow = semanticEvents {
            "p" { "strong" { +"x"; "strong" { +"y" } }; "strong" { +"z" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**xyz**"
    }

    @Test
    fun `should merge spans reopened inside a span of the same kind`() = runTest {
        // given — two adjacent nested spans are both transparent
        val flow = semanticEvents {
            "p" { "strong" { +"a"; "strong" { +"b" }; "strong" { +"c" }; +"d" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**abcd**"
    }

    @Test
    fun `should open a span after a closer and a space as Markdown`() = runTest {
        // given — the space keeps the closer and the opener in separate runs
        val flow = semanticEvents {
            "p" { "strong" { +"a" }; +" "; "em" { +"b" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a** *b*"
    }

    @Test
    fun `should open a span after a closer and a hard break as Markdown`() = runTest {
        // given — the hard break keeps the closer and the opener on separate lines
        val flow = semanticEvents {
            "p" { "strong" { +"a" }; "br" {}; "strong" { +"b" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**  \n**b**"
    }

    @Test
    fun `should separate the blocks inside an inline tag from the tag`() = runTest {
        // given — emphasis wrapping blocks stays a raw tag; without a blank line
        // after `<b>` the list would re-parse as the HTML block's raw text
        val flow = semanticEvents {
            tag("b") { "ul" { "li" { +"x" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            <b>

            - x

            </b>
        """.trimIndent()
    }

    @Test
    fun `should put an inline tag wrapping text and a block alone on its line`() = runTest {
        // given — a `<b>Lead:` line is not a CommonMark HTML block start, so on
        // re-parse the `<b>` would close at the line end and leave `</b>` orphaned
        val flow = semanticEvents {
            "p" { tag("b") { +"Lead:"; "ul" { "li" { +"x" } } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            <b>

            Lead:

            - x

            </b>
        """.trimIndent()
    }

    @Test
    fun `should separate an inline tag wrapping a block from the text before it`() = runTest {
        // given
        val flow = semanticEvents {
            +"Intro "
            tag("b") { "ul" { "li" { +"x" } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            Intro

            <b>

            - x

            </b>
        """.trimIndent()
    }

    @Test
    fun `should separate the text after an inline tag wrapping a block`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"Intro "
                tag("b") { +"Lead:"; "ul" { "li" { +"x" } } }
                +" tail"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            Intro

            <b>

            Lead:

            - x

            </b>

            tail
        """.trimIndent()
    }

    @Test
    fun `should keep an inline tag without a block inline`() = runTest {
        // given — the tag's content is held until its close, which must not
        // change how an ordinary inline tag renders
        val flow = semanticEvents {
            "p" { +"a "; tag("u") { +"b "; tag("kbd") { +"c" } }; +" d" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a <u>b <kbd>c</kbd></u> d"
    }

    @Test
    fun `should put nested inline tags wrapping a block each alone on its line`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { tag("b") { +"a"; tag("i") { +"b"; "ul" { "li" { +"x" } } } } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            <b>

            a

            <i>

            b

            - x

            </i>
            </b>
        """.trimIndent()
    }

    @Test
    fun `should keep the indentation inside a raw pre`() = runTest {
        // given
        val flow = semanticEvents {
            tag("pre") { +"\n  indented\n    more\n" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "<pre>\n  indented\n    more\n</pre>"
    }

    @Test
    fun `should keep the indentation inside a raw textarea`() = runTest {
        // given
        val flow = semanticEvents {
            tag("textarea") { +"def f():\n    return 1" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "<textarea>\n\ndef f():\n    return 1\n\n</textarea>"
    }

    @Test
    fun `should keep the indentation inside a raw code`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { tag("code") { +"a\n    b" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "<code>a\n    b</code>"
    }

    @Test
    fun `should stream custom markup before its closer`() = runTest {
        // given
        var renderedBeforeCloser = ""
        val rendered = StringBuilder()
        val flow = flow {
            emit(SemanticEvent.Mark("x:think", isTagged = true))
            emit(SemanticEvent.Text("pondering"))
            renderedBeforeCloser = rendered.toString()
            emit(SemanticEvent.Unmark("x:think", isTagged = true))
        }

        // when
        flow.asMarkdown().collect { rendered.append(it) }

        // then
        assert("pondering" in renderedBeforeCloser)
    }

    @Test
    fun `should stream a raw div before its closer`() = runTest {
        // given
        var renderedBeforeCloser = ""
        val rendered = StringBuilder()
        val flow = flow {
            emit(SemanticEvent.Mark("div", isTagged = true))
            emit(SemanticEvent.Text("hello"))
            renderedBeforeCloser = rendered.toString()
            emit(SemanticEvent.Unmark("div", isTagged = true))
        }

        // when
        flow.asMarkdown().collect { rendered.append(it) }

        // then
        assert("hello" in renderedBeforeCloser)
    }

    @Test
    fun `should render emphasis`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"This is "
                "em" { +"italic" }
                +" text."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "This is *italic* text."
    }

    @Test
    fun `should render nested strong and em`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "strong" {
                    "em" { +"bold italic" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "***bold italic***"
    }

    @Test
    fun `should render strikethrough`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"Cross "
                "del" { +"this" }
                +" out."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Cross ~~this~~ out."
    }

    @Test
    fun `should render inline code`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"Run "
                "code" { +"git status" }
                +" first."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Run `git status` first."
    }

    @Test
    fun `should widen backtick fence for inline code containing a backtick`() = runTest {
        // given — content with a literal backtick can't be wrapped in a single
        // backtick (`` `a`b` `` would close early); the fence must be one
        // backtick longer than the longest internal run.
        val flow = semanticEvents {
            "p" {
                "code" { +"a`b" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "``a`b``"
    }

    @Test
    fun `should pad inline code that begins or ends with a backtick`() = runTest {
        // given — when the content starts (or ends) with a backtick, a single
        // space is padded inside the fence so the delimiters stay distinct; a
        // GFM parser strips that leading/trailing space back out on read.
        val flow = semanticEvents {
            "p" {
                "code" { +"`x`" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "`` `x` ``"
    }

    @Test
    fun `should write a line break in inline code as a space`() = runTest {
        // given — inline code cannot span a line on re-parse, and GFM reads a
        // line ending in a code span as a space anyway
        val flow = semanticEvents {
            "p" {
                +"a "
                "code" { +"x\ny" }
                +" "
                "code" { +"\n" }
                +" b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a `x y` ` ` b"
    }

    @Test
    fun `should drop an empty inline code span`() = runTest {
        // given — a bare double backtick would open a code span that pairs
        // with a later double backtick in the paragraph (issue #218)
        val flow = semanticEvents {
            "p" {
                +"a "
                "code" { }
                +" b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a  b"
    }

    @Test
    fun `should keep a closer apart from the next opener across a dropped code span`() = runTest {
        // given — with the code span gone, the second strong directly follows
        // the first one's closer
        val flow = semanticEvents {
            "p" {
                "strong" { +"a" }
                "code" { }
                "em" { "strong" { +"b" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**<em>**b**</em>"
    }

    @Test
    fun `should label an empty link with its href`() = runTest {
        // given — `[](/x)` would leave nothing to click (issue #218)
        val flow = semanticEvents {
            "p" {
                +"a "
                "a"("href" to "/x") { }
                +" b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a [/x](/x) b"
    }

    @Test
    fun `should escape an href used as the label of an empty link`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "a"("href" to "https://example.com/*a*") { }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """[https://example.com/\*a*](https://example.com/*a*)"""
    }

    @Test
    fun `should escape the href labelling an empty link as the text of a label`() = runTest {
        // given — balanced brackets are label content, so the label path
        // leaves them as they are
        val flow = semanticEvents { "p" { "a"("href" to "/q?a[]=1") { } } }
        val expected = semanticEvents { "p" { "a"("href" to "/q?a[]=1") { +"/q?a[]=1" } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs expected.renderMarkdown()
        markdown sameAs "[/q?a[]=1](/q?a[]=1)"
    }

    @Test
    fun `should drop an emphasis span holding only an empty code span`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"a "
                "strong" { "code" { } }
                +" b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a  b"
    }

    @Test
    fun `should label a link holding only whitespace with its href`() = runTest {
        // given
        val flow = semanticEvents { "p" { "a"("href" to "/x") { +" " } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "[/x](/x)"
    }

    @Test
    fun `should label a link holding only an empty code span with its href`() = runTest {
        // given
        val flow = semanticEvents { "p" { "a"("href" to "/x") { +" "; "code" { } } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "[/x](/x)"
    }

    @Test
    fun `should keep the whitespace of a dropped link with no href`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"foo"; "a"("href" to "") { +" " }; +"bar" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "foo bar"
    }

    @Test
    fun `should label a link holding only an empty emphasis span with its href`() = runTest {
        // given
        val flow = semanticEvents { "p" { "a"("href" to "/x") { "strong" { } }; +" "; "a"("href" to "/y") { "em" { +" " } } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "[/x](/x) [/y](/y)"
    }

    @Test
    fun `should drop a code span holding an empty text`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"a "; "code" { +"" }; +" b" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a  b"
    }

    @Test
    fun `should keep a link holding an empty text as it is`() = runTest {
        // given — how a producer that knows better keeps a link empty (see
        // encodeActionableLinkRefs)
        val flow = semanticEvents { "p" { "a"("href" to "ref:7:") { +"" } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "[](ref:7:)"
    }

    @Test
    fun `should keep an empty code span in a fenced code block`() = runTest {
        // given
        val flow = semanticEvents { "pre" { "code" { } } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "```\n```"
    }

    @Test
    fun `should drop an empty link with no href`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"a "
                "a" { }
                +" b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "a  b"
    }

    @Test
    fun `should keep a closer apart from the next opener across a dropped link`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "strong" { +"a" }
                "a" { }
                "em" { "strong" { +"b" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "**a**<em>**b**</em>"
    }

    @Test
    fun `should render highlight mark`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "mark" { +"highlighted" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "==highlighted=="
    }

    @Test
    fun `should render superscript`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"E = mc"
                "sup" { +"2" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "E = mc^2^"
    }

    // Links and images

    @Test
    fun `should render inline link`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"See "
                "a"("href" to "https://example.com") { +"Example" }
                +"."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "See [Example](https://example.com)."
    }

    @Test
    fun `should render link with formatted label`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "a"("href" to "https://example.com") {
                    +"Click "
                    "strong" { +"here" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "[Click **here**](https://example.com)"
    }

    @Test
    fun `should render inline image`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                "img"(
                    "src" to "https://example.com/cat.png",
                    "alt" to "A cat"
                ) {}
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "![A cat](https://example.com/cat.png)"
    }

    @Test
    fun `should render image with missing alt as empty alt`() = runTest {
        // given — an `img` with no `alt` attribute (common in real HTML) still
        // produces a valid `![](src)` shape with an empty description.
        val flow = semanticEvents {
            "p" {
                "img"("src" to "https://example.com/x.png") {}
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "![](https://example.com/x.png)"
    }

    @Test
    fun `should render link with block paragraph content as raw HTML anchor`() = runTest {
        // given
        // When an `<a>` wraps block-level content (`<p>`, headings, etc.) the
        // Markdown `[label](url)` shape can't represent it — the label would
        // have to span paragraphs. The renderer spills the anchor as a raw
        // HTML `<a href="…">…</a>` pair instead, separated like any block-level
        // tag (blank lines at the tag↔Markdown boundaries) so the inner block
        // content parses as Markdown rather than raw HTML.
        val flow = semanticEvents {
            "a"("href" to "/page") {
                "p" { +"Body." }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <a href="/page">

            Body.

            </a>
        """.trimIndent()
    }

    @Test
    fun `should render link with heading and paragraph content as raw HTML anchor`() = runTest {
        // given
        val flow = semanticEvents {
            "a"("href" to "/berlin-2026") {
                "h3" { +"BERLIN '26" }
                "p" { +"May 18-22 · 2026" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        // The spilled `<a>` is a block-level raw tag: its content is isolated
        // by a blank line on each side, and sibling blocks inside get the
        // usual blank-line separator from `endBlock` / `startBlock`.
        markdown sameAs """
            <a href="/berlin-2026">

            ### BERLIN '26

            May 18-22 · 2026

            </a>
        """.trimIndent()
    }

    @Test
    fun `should preserve inline label before spilling raw HTML anchor on block content`() = runTest {
        // given
        // Any inline content collected into the link label before the block
        // mark arrives becomes its own block under the open tag — the tag stays
        // alone on its line (a valid HTML-block start) and the label, like the
        // block that forced the spill, is isolated by blank lines.
        val flow = semanticEvents {
            "a"("href" to "/page") {
                +"Click "
                "strong" { +"here" }
                "p" { +"Then read this." }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <a href="/page">

            Click **here**

            Then read this.

            </a>
        """.trimIndent()
    }

    @Test
    fun `should preserve all attributes when spilling a link as a raw HTML anchor`() = runTest {
        // given
        // A spilled anchor is a raw HTML tag, which (unlike Markdown link
        // syntax) can carry attributes — so every attribute survives, not just
        // href. This is what lets an actionable `ref` ride a block-wrapping link.
        val flow = semanticEvents {
            "a"("href" to "/live", "ref" to "9") {
                +"LIVE"
                "h2" { +"Headline" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <a href="/live" ref="9">

            LIVE

            ## Headline

            </a>
        """.trimIndent()
    }

    @Test
    fun `should separate consecutive sibling links spilled as raw HTML anchors`() = runTest {
        // given
        // Two block-wrapping links in a row (e.g. a "Most watched" list). Each
        // spills to a raw anchor; the separation must be consistent regardless
        // of position — no `</a><a>` jammed onto one line, every open tag alone
        // on its line, every inner heading isolated by blank lines.
        val flow = semanticEvents {
            "h2" { +"Most watched" }
            "a"("href" to "/v1", "ref" to "1") { +"1"; "h2" { +"First" } }
            "a"("href" to "/v2", "ref" to "2") { +"2"; "h2" { +"Second" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        // Sibling raw tags stay newline-tight (`</a>` then `<a>`), like
        // `</section>` / `<section>`; everything inside is blank-line separated.
        markdown sameAs """
            ## Most watched

            <a href="/v1" ref="1">

            1

            ## First

            </a>
            <a href="/v2" ref="2">

            2

            ## Second

            </a>
        """.trimIndent()
    }

    // Block-level elements

    @Test
    fun `should render horizontal rule`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Above." }
            "hr" {}
            "p" { +"Below." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            Above.
            
            ---
            
            Below.
        """.trimIndent()
    }

    @Test
    fun `should render a tagged line-start anchor wrapping block content as a block-level raw tag`() = runTest {
        // given
        // A block-wrapping `<a>` arrives as a *tagged* mark (what `parse()`
        // emits for a raw `<a …>` HTML block — distinct from the untagged-link
        // spill path above). At a line start it must render as a block-level
        // raw tag: a blank line at the tag↔Markdown boundary so the inner
        // `## heading` survives and re-parses as a heading, not raw text. This
        // is what keeps the HTML→Markdown→parse round-trip a fixpoint.
        val flow = semanticEvents {
            tag("a", "href" to "/article", "ref" to "34") {
                "h2" { +"Headline" }
                "p" { +"Body." }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <a href="/article" ref="34">
            
            ## Headline
            
            Body.
            
            </a>
        """.trimIndent()
    }

    @Test
    fun `should keep adjacent tagged anchors newline-tight`() = runTest {
        // given
        // Two block-wrapping links in a row, each a tagged `<a>` mark. Like
        // sibling `</section>` / `<section>`, the close and the next open stay
        // newline-tight (no blank line between `</a>` and `<a>`), while inner
        // content is blank-line separated.
        val flow = semanticEvents {
            tag("a", "href" to "/a", "ref" to "4") { "h2" { +"First" } }
            tag("a", "href" to "/b", "ref" to "6") { "h2" { +"Second" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <a href="/a" ref="4">
            
            ## First
            
            </a>
            <a href="/b" ref="6">
            
            ## Second
            
            </a>
        """.trimIndent()
    }

    @Test
    fun `should render a whitespace-only paragraph as nothing`() = runTest {
        // given
        // A content-less `<p> </p>` (common in captured DOMs) between two real
        // paragraphs. Its block-start is deferred until real content arrives,
        // so it emits nothing — no stray blank line that a render→parse→render
        // round-trip would then collapse, breaking the fixpoint.
        val flow = semanticEvents {
            "p" { +"First." }
            "p" { +" " }
            "p" { +"Second." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            First.
            
            Second.
        """.trimIndent()
    }

    @Test
    fun `should keep a tagged anchor that starts a paragraph inline`() = runTest {
        // given
        // A tagged inline `<a>` that is the first content of a paragraph sits
        // at a line start, but it is NOT a block-wrapping link — it must stay
        // inline. Regression: the line-start block-tag rule (combined with the
        // deferred paragraph start) once spilled it to a block-level raw tag,
        // wrongly producing `<a href>\n\nhi</a> rest`. The preceding heading
        // also checks the paragraph still gets its blank-line separation.
        val flow = semanticEvents {
            "h1" { +"Title" }
            "p" {
                tag("a", "href" to "/x") { +"hi" }
                +" rest of line"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            # Title
            
            <a href="/x">hi</a> rest of line
        """.trimIndent()
    }

    @Test
    fun `should render hard line break inside paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"Line one"
                "br" {}
                +"Line two"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Line one  \nLine two"
    }

    @Test
    fun `should drop a trailing hard break at a paragraph boundary`() = runTest {
        // given — a `<br>` as the last child of a paragraph. The hard break is
        // inline-only; reaching the block boundary makes it moot, so it is
        // dropped rather than injecting a dangling `  \n` before the next block.
        val flow = semanticEvents {
            "p" {
                +"text"
                "br" {}
            }
            "p" { +"next" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            text

            next
        """.trimIndent()
    }

    @Test
    fun `should drop a moot hard break and stray whitespace between loose blocks`() = runTest {
        // given — the Hacker News footer shape: after a block, loose inline
        // content of an image, a `<br>`, then a link, with a space on each side
        // of the `<br>`. The image is its own block (loose content), so the
        // `<br>` sits at a block boundary — it is moot, and the surrounding
        // spaces are insignificant. The round-trip would otherwise leave a moot
        // trailing hard break on the image line and a leading space on the link.
        val flow = semanticEvents {
            "p" { +"Above" }
            "img"("src" to "s.gif") {}
            +" "
            "br" {}
            +" "
            "a"("href" to "/g") { +"Guidelines" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the `<br>` and both spaces are dropped; the blocks separate
        // with a blank line and neither carries stray whitespace
        markdown sameAs """
            Above
            
            ![](s.gif)
            
            [Guidelines](/g)
        """.trimIndent()
    }

    // Trailing whitespace at line ends — a single trailing space on a line is
    // insignificant in Markdown (GFM strips it on parse), and `<br>` hard breaks
    // arrive as structural events, not literal double-spaces, so the renderer can
    // safely drop text trailing spaces at a line/block boundary. Without this the
    // renderer leaks insignificant trailing whitespace that the parser then strips
    // — making a render→parse round-trip diverge on whitespace alone.

    @Test
    fun `should drop an insignificant trailing space at a paragraph end`() = runTest {
        // given — a paragraph whose text ends with a space (as a captured DOM
        // text node often does, e.g. openJur's "Rechtskraft: ❓ ").
        val flow = semanticEvents {
            "p" { +"Done " }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the trailing space is dropped
        markdown sameAs "Done"
    }

    @Test
    fun `should drop trailing spaces before a following block`() = runTest {
        // given — loose text ending in a space, immediately followed by a
        // block-level tag (the openJur "❓ <button>" shape).
        val flow = semanticEvents {
            "h6" { +"Heading" }
            +"Label "
            tag("button") { +"Optionen" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — "Label" has no trailing space before the blank-line boundary
        markdown sameAs """
            ###### Heading
            
            Label
            
            <button>
            
            Optionen
            
            </button>
        """.trimIndent()
    }

    @Test
    fun `should keep interior spaces between inline content`() = runTest {
        // given — spaces that are *not* trailing must survive: deferral only
        // drops a space when the line actually ends, not when content follows.
        val flow = semanticEvents {
            "p" {
                +"see the "
                "a"("href" to "/x") { +"link" }
                +" now"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "see the [link](/x) now"
    }

    @Test
    fun `should drop a trailing space before a soft line break`() = runTest {
        // given — a soft break (`\n` inside a paragraph's text) preceded by a
        // space. The space is trailing on its line and is dropped.
        val flow = semanticEvents {
            "p" { +"Line one \nLine two" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "Line one\nLine two"
    }

    // Leading block-marker escaping — paragraph text that, written verbatim,
    // would re-parse as a *different* block construct (an ordered/bullet list,
    // ATX heading, blockquote, thematic break) is backslash-escaped at the line
    // start so it round-trips as the paragraph text it is. The openJur case:
    // separate `<p>1.</p>` margin numbers (Randnummern) that bare `1.` would
    // turn into an empty list item and drop.

    @Test
    fun `should escape an ordered-list marker that is paragraph text`() = runTest {
        // given — a paragraph whose entire text is "1." (an openJur margin number)
        val flow = semanticEvents { "p" { +"1." } }

        // when
        val markdown = flow.renderMarkdown()

        // then — escaped so it does not re-parse as an ordered list
        markdown sameAs "1\\."
    }

    @Test
    fun `should escape an ordered-list marker that has following content`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"1. Stop here" } }

        // when
        val markdown = flow.renderMarkdown()

        // then — only the delimiter is escaped
        markdown sameAs "1\\. Stop here"
    }

    @Test
    fun `should escape a bullet-list marker that is paragraph text`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"- item" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "\\- item"
    }

    @Test
    fun `should escape an ATX heading marker that is paragraph text`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"# not a heading" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "\\# not a heading"
    }

    @Test
    fun `should escape a blockquote marker that is paragraph text`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"> not a quote" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "\\> not a quote"
    }

    @Test
    fun `should escape a thematic break that is paragraph text`() = runTest {
        // given
        val flow = semanticEvents { "p" { +"---" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "\\---"
    }

    @Test
    fun `should not escape a marker that is not at the line start`() = runTest {
        // given — the marker characters appear mid-line, where they are plain
        // text and must not be escaped.
        val flow = semanticEvents { "p" { +"see point 1. below - now" } }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "see point 1. below - now"
    }

    @Test
    fun `should not escape markers inside a fenced code block`() = runTest {
        // given — code content is verbatim; a leading "1." or "- " is real code.
        val flow = semanticEvents {
            "pre" {
                "code" {
                    +"1. not a list\n"
                    +"- not a bullet\n"
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ```
            1. not a list
            - not a bullet
            ```
        """.trimIndent()
    }

    // Blockquote

    @Test
    fun `should render blockquote with single paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "blockquote" {
                "p" { +"A wise quote." }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "> A wise quote."
    }

    @Test
    fun `should render multi-line blockquote paragraph`() = runTest {
        // given
        val flow = semanticEvents {
            "blockquote" {
                "p" { +"Line one.\nLine two." }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            > Line one.
            > Line two.
        """.trimIndent()
    }

    @Test
    fun `should render nested blockquote`() = runTest {
        // given
        val flow = semanticEvents {
            "blockquote" {
                "p" { +"Outer." }
                "blockquote" {
                    "p" { +"Inner." }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            > Outer.
            >
            > > Inner.
        """.trimIndent()
    }

    // Lists

    @Test
    fun `should render unordered list`() = runTest {
        // given
        val flow = semanticEvents {
            "ul" {
                "li" { "p" { +"Apples" } }
                "li" { "p" { +"Bananas" } }
                "li" { "p" { +"Oranges" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - Apples
            - Bananas
            - Oranges
        """.trimIndent()
    }

    @Test
    fun `should render ordered list`() = runTest {
        // given
        val flow = semanticEvents {
            "ol" {
                "li" { "p" { +"First" } }
                "li" { "p" { +"Second" } }
                "li" { "p" { +"Third" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            1. First
            2. Second
            3. Third
        """.trimIndent()
    }

    @Test
    fun `should render nested unordered list`() = runTest {
        // given
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"Item 1" }
                    "ul" {
                        "li" { "p" { +"Nested 1.1" } }
                        "li" { "p" { +"Nested 1.2" } }
                    }
                }
                "li" { "p" { +"Item 2" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - Item 1
              - Nested 1.1
              - Nested 1.2
            - Item 2
        """.trimIndent()
    }

    @Test
    fun `should honor ordered list start attribute`() = runTest {
        // given — an `ol` with `start=5` numbers from 5, incrementing per item.
        val flow = semanticEvents {
            "ol"("start" to "5") {
                "li" { "p" { +"five" } }
                "li" { "p" { +"six" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            5. five
            6. six
        """.trimIndent()
    }

    @Test
    fun `should render ordered list nested in unordered list`() = runTest {
        // given — mixed nesting: an `ol` inside a `ul` item. The nested ordered
        // markers are indented under the unordered item's content.
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"Item" }
                    "ol" {
                        "li" { "p" { +"one" } }
                        "li" { "p" { +"two" } }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - Item
              1. one
              2. two
        """.trimIndent()
    }

    @Test
    fun `should render list item with two paragraphs as indented continuation`() = runTest {
        // given — a list item with two `p` children. Lists are always rendered
        // loose (see CLAUDE.md), but the second paragraph is emitted as an
        // indented continuation line under the marker rather than a separate
        // blank-line-separated block — locking the current streaming behavior.
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "p" { +"First para" }
                    "p" { +"Second para" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - First para
              Second para
        """.trimIndent()
    }

    @Test
    fun `should render list item with inline formatting`() = runTest {
        // given
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "p" {
                        +"Item with "
                        "strong" { +"bold" }
                        +" and "
                        "a"("href" to "https://x.test") { +"a link" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "- Item with **bold** and [a link](https://x.test)"
    }

    @Test
    fun `should keep a list item's text in one paragraph across a raw inline tag`() = runTest {
        // given - item text with no `p` around it: closing the raw `<span>`
        // must not end the item's paragraph, or the text after it (and a
        // following block) gets a blank line the re-parse does not keep
        val flow = semanticEvents {
            "ol" {
                "li" {
                    tag("span", "ref" to "1") { +"x" }
                    +" more"
                }
                "li" {
                    tag("b") { +"y" }
                    "br" { }
                    +"z"
                }
                "li" {
                    tag("span", "ref" to "2") { +"w" }
                    "pre" { "code" { +"code" } }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            1. <span ref="1">x</span> more
            2. <b>y</b>  
               z
            3. <span ref="2">w</span>
               ```
               code
               ```
        """.trimIndent()
    }

    @Test
    fun `should separate a paragraph from the list item text before it`() = runTest {
        // given - item text with no `p` around it, then a paragraph: the
        // paragraph starts its own line, never glued onto the item's text
        val flow = semanticEvents {
            "ul" {
                "li" {
                    tag("kbd") { +"Ctrl" }
                    "p" { +"copies" }
                }
                "li" {
                    +"Label"
                    "p" { +"Description" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - <kbd>Ctrl</kbd>
              copies
            - Label
              Description
        """.trimIndent()
    }

    @Test
    fun `should render list item whose only content is a link`() = runTest {
        // A list item with no leading text and no <p> wrapper — the item's
        // first (and only) content is a link. Reproduces the BBC footer nav
        // (`<ul><li><div><a>Home</a></div></li>…`, the `div` unwrapped by
        // simplifyHtml), which previously dropped the `- ` markers and rendered
        // a flat run of links instead of a list.
        // given
        val flow = semanticEvents {
            "ul" {
                "li" { "a"("href" to "https://www.bbc.com/") { +"Home" } }
                "li" { "a"("href" to "/news") { +"News" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            - [Home](https://www.bbc.com/)
            - [News](/news)
        """.trimIndent()
    }

    @Test
    fun `should render ordered list item whose first content is emphasis`() = runTest {
        // Same class of bug for inline emphasis as the first content of an
        // ordered-list item — the marker must still appear.
        // given
        val flow = semanticEvents {
            "ol" {
                "li" { "strong" { +"First" } }
                "li" { "em" { +"Second" } }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            1. **First**
            2. *Second*
        """.trimIndent()
    }

    // Fenced code blocks

    @Test
    fun `should render fenced code block with language`() = runTest {
        // given
        val flow = semanticEvents {
            "pre" {
                "code"("class" to "language-kotlin") {
                    +"fun main() = println(\"Hello\")\n"
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ```kotlin
            fun main() = println("Hello")
            ```
        """.trimIndent()
    }

    @Test
    fun `should render fenced code block without language`() = runTest {
        // given
        val flow = semanticEvents {
            "pre" {
                "code" {
                    +"plain text code block\n"
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ```
            plain text code block
            ```
        """.trimIndent()
    }

    @Test
    fun `should indent a fenced code opening fence to its list item even after an intervening block`() = runTest {
        // given — the Bing Copilot shape: a single <pre> wraps both a heading
        // (the language label) and the <code>, inside a list item. The heading
        // ends the line, so the fence open must rebuild the item's indent prefix
        // — otherwise the opening fence dropped to column 0 and, on re-parse,
        // escaped its list item (the closing fence and body stayed indented).
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "pre" {
                        "h5" { +"Javascript" }
                        "code"("class" to "language-javascript") {
                            +"x = 1\n"
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — every line of the code block sits at the item's 2-space content
        // indent. (The bare `- ` first line is a separate artifact of a <pre>
        // wrapping a block-level heading; the fix here is purely the fence indent.)
        markdown sameAsMarkdown """
            - 
              ##### Javascript
              ```javascript
              x = 1
              ```
        """.trimIndent()
        // The `- ` marker's trailing space is significant but lives at a line end
        // in the golden above, where "strip trailing whitespace on save" can erase
        // it — silently weakening the assertion to accept a renderer that drops the
        // space. Pin it explicitly; the space here sits inside the literal, safe.
        assert(markdown.lineSequence().first() == "- ")
    }

    // Tables

    @Test
    fun `should render simple table`() = runTest {
        // given
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Col A" }
                        "th" { +"Col B" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" { +"a1" }
                        "td" { +"b1" }
                    }
                    "tr" {
                        "td" { +"a2" }
                        "td" { +"b2" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Col A | Col B |
            | --- | --- |
            | a1 | b1 |
            | a2 | b2 |
        """.trimIndent()
    }

    @Test
    fun `should synthesize empty header for headerless table`() = runTest {
        // given — a table with no `th` header row (only `tbody`/`td`). GFM has
        // no headerless table; using the first row as the header would
        // misrepresent data as a header, so an empty header row is synthesized
        // and every row stays data.
        val flow = semanticEvents {
            "table" {
                "tbody" {
                    "tr" {
                        "td" { +"a" }
                        "td" { +"b" }
                    }
                    "tr" {
                        "td" { +"c" }
                        "td" { +"d" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            |  |  |
            | --- | --- |
            | a | b |
            | c | d |
        """.trimIndent()
    }

    @Test
    fun `should drop empty spacer rows in table`() = runTest {
        // given — empty `tr` rows (HN-style layout spacers) would otherwise
        // emit a lone `|`, breaking the table; they are dropped.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"A" }
                        "th" { +"B" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" { +"a1" }
                        "td" { +"b1" }
                    }
                    "tr" {}
                    "tr" {
                        "td" { +"a2" }
                        "td" { +"b2" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | A | B |
            | --- | --- |
            | a1 | b1 |
            | a2 | b2 |
        """.trimIndent()
    }

    @Test
    fun `should render ragged row with fewer cells than header`() = runTest {
        // given — a body row with fewer cells than the header. GFM tolerates
        // this (the missing trailing cells render empty); the table stays valid.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"A" }
                        "th" { +"B" }
                        "th" { +"C" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" { +"1" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | A | B | C |
            | --- | --- | --- |
            | 1 |
        """.trimIndent()
    }

    @Test
    fun `should expand colspan into padding cells`() = runTest {
        // given — GFM has no colspan; a cell with colspan=N must occupy N
        // columns (content + N-1 empty padding cells) so later cells stay
        // aligned under the correct header column.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"A" }
                        "th" { +"B" }
                        "th" { +"C" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td"("colspan" to "2") { +"x" }
                        "td" { +"y" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | A | B | C |
            | --- | --- | --- |
            | x |  | y |
        """.trimIndent()
    }

    @Test
    fun `should escape literal pipe in table cell text`() = runTest {
        // given
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"f|oo" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" { +"a|b" }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then a literal `|` in cell content must be backslash-escaped so a
        // GFM parser reads it as cell text rather than a column delimiter.
        markdown sameAs """
            | f\|oo |
            | --- |
            | a\|b |
        """.trimIndent()
    }

    @Test
    fun `should escape pipe inside inline spans in table cell`() = runTest {
        // given — render-direction of GFM table example 200: a `|` inside a
        // code span or emphasis must STILL be escaped, because GFM processes
        // cell-level `\|` before inline parsing ("including inside other
        // inline spans"). See Gfm_04_10_Test `example 200`.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"f|oo" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            +"b "
                            "code" { +"|" }
                            +" az"
                        }
                    }
                    "tr" {
                        "td" {
                            +"b "
                            "strong" { +"|" }
                            +" im"
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | f\|oo |
            | --- |
            | b `\|` az |
            | b **\|** im |
        """.trimIndent()
    }

    @Test
    fun `should render nested table as inline single-line HTML`() = runTest {
        // given — Markdown has no nested-table syntax, so a table inside a
        // table cell must be emitted as raw inline HTML on the cell's single
        // line (all structural whitespace stripped).
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "thead" {
                                    "tr" {
                                        "th" { +"A" }
                                        "th" { +"B" }
                                    }
                                }
                                "tbody" {
                                    "tr" {
                                        "td" { +"1" }
                                        "td" { +"2" }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><thead><tr><th>A</th><th>B</th></tr></thead><tbody><tr><td>1</td><td>2</td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should render inline formatting inside nested table as HTML`() = runTest {
        // given — inside the embedded HTML table, inner inline content is in
        // an HTML context, so emphasis / links serialize as HTML tags rather
        // than Markdown delimiters.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" { "strong" { +"bold" } }
                                        "td" {
                                            "a"("href" to "https://example.com") {
                                                +"link"
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td><strong>bold</strong></td><td><a href="https://example.com">link</a></td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should convert content line break inside nested table cell to br`() = runTest {
        // given — a hard line break inside a nested-table cell cannot use the
        // Markdown `  \n` form (the outer row is a single line); it must be an
        // HTML `<br>`.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" {
                                            +"line 1"
                                            "br" {}
                                            +"line 2"
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td>line 1<br>line 2</td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should escape literal pipe inside nested table cell text`() = runTest {
        // given — a literal `|` in a nested-table cell still has to be escaped:
        // the OUTER GFM cell-splitter runs before the inline HTML is handed to
        // a browser, so the whole-cell `\|` escaping must cover the embedded
        // HTML too.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" { +"a|b" }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td>a\|b</td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should render doubly nested table as inline HTML`() = runTest {
        // given — nesting recurses: a table inside a cell inside a nested
        // table is still serialized as inline HTML.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" {
                                            "table" {
                                                "tbody" {
                                                    "tr" {
                                                        "td" { +"deep" }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td><table><tbody><tr><td>deep</td></tr></tbody></table></td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should escape HTML special characters in nested table cell text`() = runTest {
        // given — inside the embedded HTML, text nodes must be HTML-escaped so
        // a stray `<`, `>` or `&` doesn't break the markup.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" { +"a < b & c > d" }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td>a &lt; b &amp; c &gt; d</td></tr></tbody></table> |
        """.trimIndent()
    }

    @Test
    fun `should render void element inside nested table cell without closing tag`() = runTest {
        // given — a void element (here `img`) inside the embedded HTML is
        // emitted as a single open tag, no closing tag.
        val flow = semanticEvents {
            "table" {
                "thead" {
                    "tr" {
                        "th" { +"Outer" }
                    }
                }
                "tbody" {
                    "tr" {
                        "td" {
                            "table" {
                                "tbody" {
                                    "tr" {
                                        "td" {
                                            "img"(
                                                "src" to "x.png",
                                                "alt" to "Cat"
                                            ) {}
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            | Outer |
            | --- |
            | <table><tbody><tr><td><img src="x.png" alt="Cat"></td></tr></tbody></table> |
        """.trimIndent()
    }

    // Front matter — an untagged `frontmatter` mark holding `entry` (key
    // attribute) / `item` marks, written back as YAML between `---` fences.
    // The YAML itself is `markanywhere-yaml`'s `YamlWriter` (see its
    // `YamlWriterTest`); these tests cover the fences and the hand-off.

    @Test
    fun `should render YAML front matter`() = runTest {
        // given
        val flow = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
            "p" { +"Body." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Hello
            author: Alice
            ---

            # Heading

            Body.
        """.trimIndent()
    }

    @Test
    fun `should render front matter as the entire document`() = runTest {
        // given
        val flow = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Standalone" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Standalone
            ---
        """.trimIndent()
    }

    @Test
    fun `should render entry and item outside front matter as raw tags`() = runTest {
        // given — the names are Markdown-native only inside a `frontmatter`
        val flow = semanticEvents {
            "p" { "entry"("key" to "x") { +"y" } }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """<entry key="x">y</entry>"""
    }

    // Tagged HTML pass-through

    @Test
    fun `should pass through tagged inline HTML`() = runTest {
        // given
        val flow = semanticEvents {
            "p" {
                +"Inline "
                tag("span", "class" to "warn") { +"warning" }
                +" tag."
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """Inline <span class="warn">warning</span> tag."""
    }

    @Test
    fun `should render details semantic element with newlines around content`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Before." }
            tag("details") {
                tag("summary") { +"Click" }
                +"Hidden content."
            }
            "p" { +"After." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        // Block-level semantic elements split open/close tags onto their own
        // lines (no indentation), and isolate their Markdown content with blank
        // lines so it stays parseable; adjacent tags (<details>/<summary>) stay
        // tight.
        markdown sameAs """
            Before.

            <details>
            <summary>

            Click

            </summary>

            Hidden content.

            </details>

            After.
        """.trimIndent()
    }

    @Test
    fun `should render button form element with newlines around content`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Before." }
            tag("button", "type" to "submit") { +"Submit" }
            "p" { +"After." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            Before.

            <button type="submit">

            Submit

            </button>

            After.
        """.trimIndent()
    }

    @Test
    fun `should render section semantic element with newlines around content`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Before." }
            tag("section", "class" to "intro") {
                "p" { +"Section body." }
            }
            "p" { +"After." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            Before.

            <section class="intro">

            Section body.

            </section>

            After.
        """.trimIndent()
    }

    @Test
    fun `should render untagged button element with newlines around content`() = runTest {
        // given
        // Simulates the simplifying HTML transformer, which emits everything
        // as `isTagged = false` even for tags without a Markdown equivalent.
        val flow = semanticEvents {
            "p" { +"Before." }
            "button"("type" to "submit") { +"Submit" }
            "p" { +"After." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            Before.

            <button type="submit">

            Submit

            </button>

            After.
        """.trimIndent()
    }

    @Test
    fun `should keep a button inside the heading it labels`() = runTest {
        // given — a heading whose only content is a disclosure button (the
        // WAI-ARIA APG accordion, issue #89): a Markdown heading is one line,
        // so the block-level form of the tag would leave the heading empty
        val flow = semanticEvents {
            "h2" {
                tag("button", "type" to "button", "aria-expanded" to "false") {
                    +"Aloha Macadamia"
                }
            }
            "p" { +"Pineapple ice cream." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            ## <button type="button" aria-expanded="false">Aloha Macadamia</button>
            
            Pineapple ice cream.
        """.trimIndent()
    }

    @Test
    fun `should keep an untagged button inline among heading text`() = runTest {
        // given — the untagged fallback of a hand-built stream renders the same
        val flow = semanticEvents {
            "h3" {
                +"Flavor "
                "button" { +"Toggle" }
                +" details"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "### Flavor <button>Toggle</button> details"
    }

    @Test
    fun `should keep a void control inside the heading it sits in`() = runTest {
        // given — a void element ends its line only when it is a block of its
        // own, which nothing inside a single-line heading can be
        val flow = semanticEvents {
            "h2" {
                tag("input", "type" to "checkbox") {}
                +" Done"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """## <input type="checkbox"> Done"""
    }

    @Test
    fun `should keep a block-level tag the parser cannot read inline out of a heading`() = runTest {
        // given — only phrasing content the parser keeps inline may join the
        // heading line: `iframe` and `textarea` are dropped mid-line, `select`
        // loses its options, and the rest can hold Markdown blocks whose tags
        // re-parse as literal text inside a heading
        val names = listOf(
            "iframe", "textarea", "select", "datalist", "object",
            "menu", "details", "section", "dialog", "form"
        )

        names.forEach { name ->
            val flow = semanticEvents {
                "h2" {
                    +"T "
                    tag(name) { +"body" }
                }
            }

            // when
            val markdown = flow.renderMarkdown()

            // then
            assert(markdown.lines().first() == "## T")
            assert("<$name>" in markdown.lines())
        }
    }

    @Test
    fun `should render a block-level tag nested in a heading by its own context`() = runTest {
        // given — the nearest enclosing block decides: a button inside a
        // section that already broke out of the heading line is a block again
        val flow = semanticEvents {
            "h2" {
                tag("section") {
                    tag("button") { +"Toggle" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        assert("<button>" in markdown.lines())
        assert("</button>" in markdown.lines())
    }

    @Test
    fun `should keep a heading on one line across a soft break before a void control`() = runTest {
        // given — a soft break inside a heading would end the heading line, so
        // the control after it would open a paragraph of its own on re-parse
        val flow = semanticEvents {
            "h2" {
                +"a"
                +"\n"
                tag("input") {}
                +"b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs "## a <input>b"
    }

    @Test
    fun `should keep a button inside a heading inside a list item`() = runTest {
        // given — the accordion as the Ben & Jerry's flavor graveyard lays it out
        val flow = semanticEvents {
            "ul" {
                "li" {
                    "h2" { tag("button") { +"Aloha Macadamia" } }
                    "p" { +"Pineapple ice cream." }
                }
                "li" {
                    "h2" { tag("button") { +"Bovinity Divinity" } }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            - ## <button>Aloha Macadamia</button>
            
              Pineapple ice cream.
            - ## <button>Bovinity Divinity</button>
        """.trimIndent()
    }

    @Test
    fun `should render untagged section element with newlines around content`() = runTest {
        // given
        val flow = semanticEvents {
            "p" { +"Before." }
            "section"("id" to "intro") {
                "p" { +"Body." }
            }
            "p" { +"After." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            Before.

            <section id="intro">

            Body.

            </section>

            After.
        """.trimIndent()
    }

    @Test
    fun `should render void input element without closing tag`() = runTest {
        // given
        val flow = semanticEvents {
            "form"("action" to "/search", "method" to "GET") {
                "input"("type" to "search", "name" to "q") { }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        // Void HTML elements (`input`, `link`, `meta`, etc.) must not emit a
        // closing tag — `</input>` is invalid HTML.
        markdown sameAs """
            <form action="/search" method="GET">
            <input type="search" name="q">
            </form>
        """.trimIndent()
    }

    @Test
    fun `should render a keygen the HTML parser treats as void without closing tag`() = runTest {
        // given
        val flow = semanticEvents {
            "form" {
                "keygen"("name" to "key") { }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <form>
            <keygen name="key">
            </form>
        """.trimIndent()
    }

    @Test
    fun `should render nav semantic element with newlines around content`() = runTest {
        // given
        val flow = semanticEvents {
            tag("nav") {
                "ul" {
                    "li" { "p" { +"Home" } }
                    "li" { "p" { +"About" } }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <nav>

            - Home
            - About

            </nav>
        """.trimIndent()
    }

    @Test
    fun `should keep adjacent block tags tight with no blank line between them`() = runTest {
        // given — a block tag immediately followed/preceded by another block
        // tag (no Markdown content between) stays tight: newline only, no blank.
        val flow = semanticEvents {
            tag("details") {
                tag("summary") { +"Click" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <details>
            <summary>

            Click

            </summary>
            </details>
        """.trimIndent()
    }

    // Structural inter-block whitespace — the shape a *re-parsed* HTML block
    // produces: the parser emits the source line breaks between block-level
    // tags (`<header>\n<nav>`) as whitespace-only `text` events. The reverse
    // renderer previously amplified each into a blank line, and since every
    // render left those text events behind, the blank lines grew on every
    // render→parse round-trip (never converging). These lock the fix in at the
    // unit level — the end-to-end dump round-trip was the only thing catching it.

    @Test
    fun `should keep adjacent block tags tight across a structural newline text event`() = runTest {
        // given — `<header>` then a whitespace-only `\n` text event then
        // `<nav>`, exactly as the parser re-emits an HTML block's line breaks.
        val flow = semanticEvents {
            tag("header") {
                +"\n"
                tag("nav") {
                    +"\n"
                    "p" { +"Home" }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the structural newlines are dropped: the tags stay tight and
        // the content gets a single blank-line separation (not amplified).
        markdown sameAs """
            <header>
            <nav>
            
            Home
            
            </nav>
            </header>
        """.trimIndent()
    }

    @Test
    fun `should not let structural whitespace text events accumulate blank lines`() = runTest {
        // when — two streams differing only in how many whitespace-only text
        // events sit between the block tag and its content (one vs. five): the
        // root cause of the round-trip accumulation was that more such events
        // produced more blank lines.
        suspend fun render(blankRuns: Int) = semanticEvents {
            tag("section") {
                repeat(blankRuns) { +"\n" }
                "p" { +"Body" }
            }
        }.renderMarkdown()

        // then — both render identically, to a single blank separation
        val expected = """
            <section>

            Body

            </section>
        """.trimIndent()
        render(1) sameAs expected
        render(5) sameAs expected
    }

    @Test
    fun `should preserve blank lines inside fenced code despite the structural whitespace rule`() = runTest {
        // given — a blank line *inside* a code block is significant content and
        // must survive (the structural-whitespace drop is gated off in pre/code).
        val flow = semanticEvents {
            "pre" {
                "code" {
                    +"line 1\n"
                    +"\n"
                    +"line 3\n"
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ```
            line 1

            line 3
            ```
        """.trimIndent()
    }

    // Soft line breaks emitted as standalone `\n` text events — the shape the
    // parser re-emits a Markdown soft break in (`a\nb` parses to text "a",
    // text "\n", text "b"). Unlike a structural inter-block `\n` (which arrives
    // at line start), a soft break sits mid-line after real content, so it is
    // meaningful and must be preserved. Dropping it merged the lines (`ab`) and
    // broke the render→parse→render fixpoint for every paragraph carrying one.

    @Test
    fun `should preserve a soft break emitted as a standalone newline text event`() = runTest {
        // given — a paragraph whose soft line break arrives as its own
        // whitespace-only `\n` text event between two content events
        val flow = semanticEvents {
            "p" {
                +"a"
                +"\n"
                +"b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the soft break survives; dropping it would render `ab`
        markdown sameAs "a\nb"
    }

    @Test
    fun `should drop the source newline that follows a hard break`() = runTest {
        // given — a hard break (`<br>`) followed by the source line break the
        // parser emits after it (`foo  \nbar` parses to text "foo", br, text
        // "\n", text "bar"). The `\n` is absorbed by the hard break and must
        // not also render as a separate soft break.
        val flow = semanticEvents {
            "p" {
                +"foo"
                "br" {}
                +"\n"
                +"bar"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — exactly one hard break, no extra soft-break newline
        markdown sameAs "foo  \nbar"
    }

    @Test
    fun `should escape a leading block marker after a soft break`() = runTest {
        // given — a soft break followed by content that begins with a block
        // marker (`a\n# b`). On the continuation line `# b` is paragraph text,
        // not a heading, so it must be escaped to survive re-parsing.
        val flow = semanticEvents {
            "p" {
                +"a"
                +"\n"
                +"# b"
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the marker is escaped so the line does not re-parse as a heading
        markdown sameAs "a\n\\# b"
    }

    // Loose inline content at block level — the shapes real HTML produces once
    // containers are unwrapped (children not wrapped in a paragraph). These
    // guard the block-separation gaps that previously only the end-to-end dump
    // goldens caught.

    @Test
    fun `should isolate inline content that is a block tag's only child`() = runTest {
        // given — a link directly inside a block tag (no wrapping paragraph),
        // as in an unwrapped <nav>.
        val flow = semanticEvents {
            tag("nav") {
                "a"("href" to "/home") { +"Home" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — the inline content is blank-isolated so it parses as Markdown
        markdown sameAs """
            <nav>

            [Home](/home)

            </nav>
        """.trimIndent()
    }

    @Test
    fun `should separate a heading from following loose text`() = runTest {
        // given — bare text directly after a heading (not wrapped in a <p>)
        val flow = semanticEvents {
            "h6" { +"Title" }
            +"Body text"
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ###### Title

            Body text
        """.trimIndent()
    }

    @Test
    fun `should separate loose inline content from a following list`() = runTest {
        // given — the unwrapped-<nav> shape: a loose link followed by a list,
        // neither wrapped in a paragraph.
        val flow = semanticEvents {
            tag("nav") {
                "a"("href" to "/logo") { +"Logo" }
                "ul" {
                    "li" { "p" { +"One" } }
                    "li" { "p" { +"Two" } }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — a blank line separates the loose link from the list
        markdown sameAs """
            <nav>

            [Logo](/logo)

            - One
            - Two

            </nav>
        """.trimIndent()
    }

    @Test
    fun `should separate loose inline content from a following block tag`() = runTest {
        // given — a loose link followed by a nested block tag inside a block tag
        val flow = semanticEvents {
            tag("nav") {
                "a"("href" to "/a") { +"A" }
                tag("form") {
                    "input"("type" to "text") { }
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — blank before the <form>; the void <input> stays tight
        markdown sameAs """
            <nav>

            [A](/a)

            <form>
            <input type="text">
            </form>
            </nav>
        """.trimIndent()
    }

    @Test
    fun `should separate a paragraph from preceding loose text on the same line`() = runTest {
        // given — loose text at the start of the document, then a paragraph:
        // two blocks in HTML (`A<p>B</p>`), so they must not share a paragraph
        val flow = semanticEvents {
            +"A"
            "p" { +"B" }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then — a blank line, not the soft break that re-parses as `A B`
        markdown sameAs """
            A

            B
        """.trimIndent()
    }

    @Test
    fun `should separate a paragraph from preceding loose text inside a block tag`() = runTest {
        // given — the same shape one level down, inside a raw block tag
        val flow = semanticEvents {
            tag("section") {
                +"A"
                "p" { +"B" }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            <section>

            A

            B

            </section>
        """.trimIndent()
    }

    // Combined document

    @Test
    fun `should render a complete small document`() = runTest {
        // given
        val flow = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Demo" }
            }
            "h1" { +"Demo" }
            "p" {
                +"A short paragraph with "
                "strong" { +"bold" }
                +", "
                "em" { +"italic" }
                +", and a "
                "a"("href" to "https://example.com") { +"link" }
                +"."
            }
            "ul" {
                "li" { "p" { +"one" } }
                "li" { "p" { +"two" } }
            }
            "pre" {
                "code"("class" to "language-kotlin") {
                    +"val x = 1\n"
                }
            }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Demo
            ---

            # Demo

            A short paragraph with **bold**, *italic*, and a [link](https://example.com).

            - one
            - two

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
    }

    @Test
    fun `should not escape link label content against emphasis opened outside the label`() = runTest {
        // An `<em>` wrapping a link: a literal `*` in the *link label* must NOT be
        // escaped against the outer em — only against emphasis opened *inside* the
        // label (here there is none). spanEscapeMask scopes label escaping to the
        // enclosing Inline run up to the Link frame, so the label `*` stays
        // unescaped — as long as it cannot open emphasis by itself, which would
        // escape it anywhere. Render-only; the parse/fixpoint side (the parser
        // keeps the lone label `*` literal, issue #58) is pinned in
        // markanywhere-html's EmphasisDelimiterRoundTripTest.
        // when
        val markdown = semanticEvents {
            "p" { "em" { +"x "; "a"("href" to "u") { +"a * b" }; +" y" } }
        }.renderMarkdown()
        // then
        markdown sameAs "*x [a * b](u) y*"
    }

    @Test
    fun `should render a table caption as a paragraph above the table`() = runTest {
        // GFM has no caption syntax, so the caption degrades to the block that
        // precedes the table. It must be blank-line separated: a caption line
        // directly above the header row makes the whole table paragraph
        // continuation text on re-parse (tables never interrupt a paragraph).
        // when
        val markdown = semanticEvents {
            "table" {
                "caption" { +"Q3 revenue" }
                "tr" { "th" { +"a" }; "th" { +"b" } }
                "tr" { "td" { +"1" }; "td" { +"2" } }
            }
        }.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            Q3 revenue
            
            | a | b |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()
    }

    @Test
    fun `should render inline content of a table caption`() = runTest {
        // when
        val markdown = semanticEvents {
            "table" {
                "caption" { +"See "; "strong" { +"note" } }
                "tr" { "td" { +"1" } }
            }
        }.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            See **note**
            
            |  |
            | --- |
            | 1 |
        """.trimIndent()
    }

    @Test
    fun `should synthesize a list for a list item whose list wrapper is missing`() = runTest {
        // An upstream operator that unwraps a list container while keeping its
        // items leaves `li` marks with no enclosing list. The renderer must
        // degrade to a plain list instead of failing the whole document.
        // when
        val markdown = semanticEvents {
            "p" { +"before" }
            "li" { +"Home" }
            "li" { +"About" }
            "p" { +"after" }
        }.renderMarkdown()

        // then - consecutive orphan items share one synthesized list
        markdown sameAsMarkdown """
            before
            
            - Home
            - About
            
            after
        """.trimIndent()
    }

    @Test
    fun `should nest orphan list items under the enclosing list item`() = runTest {
        // An unwrapped nested list container (a custom element the catch-all
        // flattens) leaves its items directly inside the parent item. They
        // are the parent's sub-list, not its siblings.
        // when
        val markdown = semanticEvents {
            "ul" {
                "li" {
                    +"Parent"
                    "li" { +"a" }
                    "li" { +"b" }
                }
                "li" { +"Sibling" }
            }
        }.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            - Parent
              - a
              - b
            - Sibling
        """.trimIndent()
    }

    @Test
    fun `should render a dialog as a block level raw tag`() = runTest {
        // when
        val markdown = semanticEvents {
            "dialog"("id" to "consent") {
                "h2" { +"Cookies" }
                "p" { +"We use cookies." }
            }
        }.renderMarkdown()

        // then
        markdown sameAsMarkdown """
            <dialog id="consent">
            
            ## Cookies
            
            We use cookies.
            
            </dialog>
        """.trimIndent()
    }

    @Test
    fun `MARKDOWN_NATIVE_MARK_NAMES must match the names rendered as Markdown`() = runTest {
        // The set is a public contract producers key `isTagged` off, but it is
        // hand-maintained beside a `when` that cannot be derived from it. Pin it
        // to behaviour: an untagged mark named in the set must NOT emit its own
        // literal tag, and one outside it must.
        // when
        val rendersAsTag = mutableSetOf<String>()
        for (name in MARKDOWN_NATIVE_MARK_NAMES + NON_NATIVE_SAMPLE) {
            val markdown = semanticEvents { name("id" to "x") { +"content" } }.renderMarkdown()
            if ("<$name" in markdown) rendersAsTag += name
        }

        // then
        assert(rendersAsTag.intersect(MARKDOWN_NATIVE_MARK_NAMES).isEmpty())
        assert(rendersAsTag == NON_NATIVE_SAMPLE)
    }

    @Test
    fun `should render a tagged mark as a literal tag even when Markdown native`() = runTest {
        // The flag, not the name, decides: the same `em` renders both ways.
        // when
        val untagged = semanticEvents { "p" { "em" { +"x" } } }.renderMarkdown()
        val tagged = semanticEvents(tagged = true) { "p" { "em" { +"x" } } }.renderMarkdown()

        // then
        untagged sameAs "*x*"
        tagged sameAs "<p><em>x</em></p>"
    }

    @Test
    fun `should render ruby annotations as inline raw HTML`() = runTest {
        // when
        val markdown = semanticEvents {
            "p" {
                "ruby" { +"漢字"; "rt" { +"kanji" } }
                +" is hard"
            }
        }.renderMarkdown()

        // then
        markdown sameAs "<ruby>漢字<rt>kanji</rt></ruby> is hard"
    }

    @Test
    fun `should close the front matter fence on its own line after an item without content`() = runTest {
        // given — the YAML writer ends the dangling `-` line itself, so the
        // closing fence never lands on it
        val flow = semanticEvents {
            "frontmatter" {
                "item" { "x" { } }
            }
            "p" { +"Body." }
        }

        // when
        val markdown = flow.renderMarkdown()

        // then
        markdown sameAs """
            ---
            -
            ---

            Body.
        """.trimIndent()
    }

}

// A spread of names the renderer has no Markdown syntax for: sectioning,
// interactive, form-associated, definition lists, inline formatting without a
// Markdown delimiter, and the table parts GFM cannot express.
private val NON_NATIVE_SAMPLE = setOf(
    "section", "nav", "article", "aside", "header", "footer", "main",
    "figure", "figcaption", "details", "summary", "address", "hgroup",
    "dialog", "search",
    "form", "fieldset", "legend", "button", "select", "textarea",
    "dl", "dt", "dd",
    "sub", "u", "s", "i", "b", "small", "cite", "abbr", "kbd", "samp",
    "var", "time", "q", "dfn", "ins",
    "ruby", "rt", "rp",
    "menu",
    "tfoot", "colgroup",
)
