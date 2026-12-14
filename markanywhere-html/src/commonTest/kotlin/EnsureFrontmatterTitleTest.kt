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

package com.xemantic.markanywhere.html

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.sameAs
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.flow.mergeAdjacentText
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.parse.parse
import com.xemantic.markanywhere.render.renderMarkdown
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * [ensureFrontmatterTitle] guarantees that a stream carrying a leading `h1`
 * starts with a `frontmatter` mark holding a top-level `title` entry —
 * deriving a missing title from the `h1` text and synthesizing a frontmatter
 * when none exists at all.
 */
class EnsureFrontmatterTitleTest {

    @Test
    fun `should pass through a frontmatter that already defines a title`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Existing" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Existing" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should inject the first h1 text as title into a titleless frontmatter`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Hello" }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Hello" }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should synthesize a frontmatter from the first h1 when none exists`() = runTest {
        // given
        val input = semanticEvents {
            "h1" { +"Hello" }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            "h1" { +"Hello" }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should leave a stream without frontmatter and without leading h1 untouched`() = runTest {
        // given
        val input = semanticEvents {
            "p" { +"Body." }
            "h1" { +"Late heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "p" { +"Body." }
            "h1" { +"Late heading" }
        }
    }

    @Test
    fun `should flush a titleless frontmatter unchanged when the next block is not an h1`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should collapse inline markup in the h1 to plain text`() = runTest {
        // given
        val input = semanticEvents {
            "h1" {
                +"Hello "
                "em" { +"semantic" }
                +" world"
            }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello semantic world" }
            }
            "h1" {
                +"Hello "
                "em" { +"semantic" }
                +" world"
            }
        }
    }

    @Test
    fun `should keep a derived title verbatim leaving YAML quoting to the renderer`() = runTest {
        // given
        val input = semanticEvents {
            "h1" { +"Q: What is \"markanywhere\"?" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Q: What is \"markanywhere\"?" }
            }
            "h1" { +"Q: What is \"markanywhere\"?" }
        }
    }

    @Test
    fun `should trim and collapse whitespace in the derived title`() = runTest {
        // given
        val input = semanticEvents {
            "h1" {
                +"  Hello   "
                +" world "
            }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello world" }
            }
            "h1" {
                +"  Hello   "
                +" world "
            }
        }
    }

    @Test
    fun `should keep a non-breaking space inside the derived title trimming the edges`() = runTest {
        // given — NBSP inside is content, not HTML whitespace, as for a
        // <title> read by simplifyHtml; at the edges (typically after an
        // icon) it is padding, which would only force the title into quotes
        val input = semanticEvents {
            "h1" { +"\u00A0Foo\u00A0Bar\u00A0\n" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Foo\u00A0Bar" }
            }
            "h1" { +"\u00A0Foo\u00A0Bar\u00A0\n" }
        }
    }

    @Test
    fun `should not derive a title from a heading of non-breaking spaces`() = runTest {
        // given
        val input = semanticEvents {
            "h1" { +"\u00A0\u00A0" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "h1" { +"\u00A0\u00A0" }
        }
    }

    @Test
    fun `should not mistake a nested title entry for a top-level one`() = runTest {
        // given — only a direct child `entry key=title` counts
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") {
                    "entry"("key" to "title") { +"Dr." }
                }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") {
                    "entry"("key" to "title") { +"Dr." }
                }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should keep blank text between the frontmatter and the h1 in source order`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            +"\n"
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
            }
            +"\n"
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should include the alt of an image in the h1 in the derived title`() = runTest {
        // given — the heading's accessible name is its text plus the image's alt
        val input = semanticEvents {
            "h1" {
                +"Logo "
                "img"("alt" to "Acme", "src" to "logo.png") { }
            }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Logo Acme" }
            }
            "h1" {
                +"Logo "
                "img"("alt" to "Acme", "src" to "logo.png") { }
            }
        }
    }

    @Test
    fun `should derive the title from an image-only h1`() = runTest {
        // given — a masthead: a link wrapping a named graphic, no text at all
        val input = semanticEvents {
            "h1" {
                "a"("href" to "/") {
                    "img"("alt" to "News") { }
                }
            }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"News" }
            }
            "h1" {
                "a"("href" to "/") {
                    "img"("alt" to "News") { }
                }
            }
        }
    }

    @Test
    fun `should derive the title from parsed Markdown whose h1 holds an image`() = runTest {
        // given
        val document = flowOf("# ![Acme](logo.png) Docs\n\nSome text.")

        // when
        val markdown = document.parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Acme Docs
            ---

            # ![Acme](logo.png) Docs

            Some text.
        """.trimIndent()
    }

    @Test
    fun `should not derive a title from an h1 without text`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should flush a titleless frontmatter at the end of the stream`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
        }
    }

    @Test
    fun `should synthesize a frontmatter for parsed Markdown starting with an h1`() = runTest {
        // given
        val document = flowOf("# Hello\n\nSome text.")

        // when
        val markdown = document.parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Hello
            ---

            # Hello

            Some text.
        """.trimIndent()
    }

    @Test
    fun `should inject a title into parsed Markdown with a titleless frontmatter`() = runTest {
        // given
        val document = flowOf(
            """
            ---
            author: Alice
            ---

            # Hello

            Some text.
            """.trimIndent()
        )

        // when
        val markdown = document.parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        markdown sameAs """
            ---
            title: Hello
            author: Alice
            ---

            # Hello

            Some text.
        """.trimIndent()
    }

    @Test
    fun `should synthesize the frontmatter before leading blank text`() = runTest {
        // given — a leading structural newline before the h1
        val input = semanticEvents {
            +"\n"
            "h1" { +"Hello" }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — the frontmatter must be the very first event for
        // wrapInHtmlDocument to read it
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            +"\n"
            "h1" { +"Hello" }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should put a derived title into the head despite leading blank text`() = runTest {
        // given
        val input = semanticEvents {
            +"\n"
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle().wrapInHtmlDocument()

        // then
        output sameAs semanticEvents {
            "html" {
                "head" {
                    "title" { +"Hello" }
                }
                "body" {
                    +"\n"
                    "h1" { +"Hello" }
                }
            }
        }
    }

    @Test
    fun `should replace a null title entry with the derived title`() = runTest {
        // given — a bare `title:` line
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "draft", "type" to "bool") { +"true" }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — replaced in place, not duplicated
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "draft", "type" to "bool") { +"true" }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should replace a blank title entry with the derived title`() = runTest {
        // given — `title: ""` and `title: "  "` carry no title
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"  " }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should respell a title entry in another letter case as title`() = runTest {
        // given — wrapInHtmlDocument reads a `Title` key as the title, but
        // front matter readers matching keys case-sensitively (Jekyll) do not
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") { +"My Page" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"My Page" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should replace a blank title entry in any letter case with the derived title`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "TITLE") { +" " }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — replaced in place, spelled as every reader reads it
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should respell a usable title variant following a blank title entry dropping the blank one`() = runTest {
        // given — wrapInHtmlDocument skips a blank entry, as simplifyHtml
        // never extracts one, and reads the later variant, while a
        // case-sensitive reader (Jekyll, Hugo) reads only the blank `title`
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +" " }
                "entry"("key" to "Title") { +"Later" }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — the blank entry carried nothing for either reader
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Later" }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should drop a blank title variant following a usable title entry`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Foo" }
                "entry"("key" to "TITLE") { }
            }
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — a single title entry, which no reader can take for another
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Foo" }
            }
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should keep a title entry holding a nested structure instead of deriving a title`() = runTest {
        // given — no reader shows a mapping as the page title, but replacing
        // it would delete the author's content (localized titles, say)
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                    "entry"("key" to "de") { +"Hallo" }
                }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                    "entry"("key" to "de") { +"Hallo" }
                }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop a title variant a nested title entry beats`() = runTest {
        // given — a case-sensitive reader (Jekyll) reads `title`, the
        // localized titles, whatever variant follows it, and so does
        // wrapInHtmlDocument, as it does a title kept as source
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                    "entry"("key" to "de") { +"Hallo" }
                }
                "entry"("key" to "Title") { +"Hello" }
                "entry"("key" to "TITLE") { +" " }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                    "entry"("key" to "de") { +"Hallo" }
                }
            }
            "h1" { +"Heading" }
        }
    }


    @Test
    fun `should keep only the title variant wrapInHtmlDocument reads beside a nested title entry`() = runTest {
        // given — two variants spelled alike are a duplicate key, which makes
        // js-yaml reject the whole front matter
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"Hello" }
                }
                "entry"("key" to "title") { +"First" }
                "entry"("key" to "title") { +"Second" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"Hello" }
                }
                "entry"("key" to "title") { +"Second" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should not add a title entry to a frontmatter whose root is a sequence`() = runTest {
        // given — a title entry beside the items would make the root neither
        // a mapping nor a sequence, which no YAML reader loads
        val input = semanticEvents {
            "frontmatter" {
                "item" { +"a" }
                "item" { +"b" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "item" { +"a" }
                "item" { +"b" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should respell a title variant following a null title entry dropping the null one`() = runTest {
        // given — wrapInHtmlDocument skips the null entry and reads the
        // variant after it as the title
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "Title") { +"Real" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should keep a title variant following a null title entry in the head`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "Title") { +"Real" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle().wrapInHtmlDocument()

        // then
        output sameAs semanticEvents {
            "html" {
                "head" {
                    "title" { +"Real" }
                }
                "body" {
                    "h1" { +"Heading" }
                }
            }
        }
    }

    @Test
    fun `should keep a nested title entry dropping a blank variant following it`() = runTest {
        // given — the blank variant carries nothing, the nested entry does
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
                "entry"("key" to "Title") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should keep a nested title entry dropping a null variant following it`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
                "entry"("key" to "Title", "type" to "null") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should replace a title entry holding an empty collection with the derived title`() = runTest {
        // given — `title: []`
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "seq") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should put the derived title in the first of several empty title entries`() = runTest {
        // given — `Title: ""` then `title:`
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") { }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "null") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should replace an unreadable title variant with the derived title`() = runTest {
        // given — `Title: []`, which wrapInHtmlDocument skips; a `title`
        // entry beside it would duplicate the key for a reader folding case
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title", "type" to "seq") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should move a frontmatter preceded by blank text ahead of it`() = runTest {
        // given — blank text before the first element is insignificant, and
        // renderMarkdown drops it, but wrapInHtmlDocument reads only a
        // frontmatter opening the stream
        val input = semanticEvents {
            +"\n"
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
                "entry"("key" to "author") { +"Alice" }
            }
            +"\n"
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should put the title of a frontmatter preceded by blank text into the head`() = runTest {
        // given
        val input = semanticEvents {
            +"\n"
            "frontmatter" {
                "entry"("key" to "title") { +"Page" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle().wrapInHtmlDocument()

        // then
        output sameAs semanticEvents {
            "html" {
                "head" {
                    "title" { +"Page" }
                }
                "body" {
                    +"\n"
                    "h1" { +"Heading" }
                }
            }
        }
    }

    @Test
    fun `should drop a blank title entry following a usable one`() = runTest {
        // given — a front matter reader keeps the later duplicate, so the
        // blank entry would hide the title wrapInHtmlDocument reads
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop a usable title entry a later one kept as source supersedes`() = runTest {
        // given — `title: A` then `title: "B\n  C"`: a later-wins reader
        // reads `B C`, so does wrapInHtmlDocument read no title; keeping `A`
        // would be a duplicate key, which js-yaml rejects
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — the value kept as source is content, so no title is derived
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should move a superseding title kept as source ahead of a verbatim line`() = runTest {
        // given — `title: A\n? x\ntitle: "B\n  C"`: dropping `A` would put
        // `? x` first, which front matter detection refuses, and keeping it
        // beside the later title would be a duplicate key js-yaml rejects;
        // the readers read `{title: "B C", x: null}` either way
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                +"? x\n"
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
                +"? x\n"
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should keep the order of the kept title entries moving one ahead of a verbatim line`() = runTest {
        // given — readers keep the last of duplicate keys: `v2 b` here, and
        // `B` in the second, so only the earliest kept title entry may move
        // into the dropped first slot — moving the read one would put it
        // ahead of the others; the nested variant is a key of its own to a
        // case-sensitive reader, so no duplicate supersedes it
        val keptAsSource = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                +"? x\n"
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"N" }
                }
                "entry"("key" to "title", "type" to "verbatim") { +" \"v2\n  b\"\n" }
            }
            "h1" { +"Heading" }
        }
        val scalarLast = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                +"? x\n"
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"N" }
                }
                "entry"("key" to "title") { +"B" }
            }
            "h1" { +"Heading" }
        }

        // when
        val keptAsSourceOutput = keptAsSource.ensureFrontmatterTitle()
        val scalarLastOutput = scalarLast.ensureFrontmatterTitle()

        // then
        keptAsSourceOutput sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"N" }
                }
                +"? x\n"
                "entry"("key" to "title", "type" to "verbatim") { +" \"v2\n  b\"\n" }
            }
            "h1" { +"Heading" }
        }
        scalarLastOutput sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") {
                    "entry"("key" to "en") { +"N" }
                }
                +"? x\n"
                "entry"("key" to "title") { +"B" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop a later title variant an entry kept as source beats`() = runTest {
        // given — a case-sensitive reader (Jekyll) reads `title`, kept as
        // source, whatever variant follows it
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
                "entry"("key" to "Title") { +"Variant" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "verbatim") { +" \"B\n  C\"\n" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop an unreadable title entry following a usable one`() = runTest {
        // given — `title: Real` then `title: []`: a later-wins reader would
        // read the collection, and js-yaml rejects the duplicate key outright
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "seq") { }
                "entry"("key" to "tags") { +"x" }
            }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — decided without an h1, as a usable title needs none
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "tags") { +"x" }
            }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should keep only the title variant wrapInHtmlDocument reads`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") { +"First" }
                "entry"("key" to "TITLE") { +"Last" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Last" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop every other empty title entry when deriving the title`() = runTest {
        // given — a front matter reader keeps the later `title:`, which
        // would hide the derived title in the first slot
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title", "type" to "null") { }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should keep a later nested title entry dropping an earlier null one`() = runTest {
        // given — `title:` then `title: {en: Hello}`; js-yaml would reject
        // the duplicate key, and only the null one carries nothing
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"Hello" }
                }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should drop an unreadable title entry a later duplicate supersedes`() = runTest {
        // given — `title: A\ntitle: "v1\n  a"\ntitle: B` and the same with a
        // mapping in the middle: the readers read `B`, and keeping the
        // superseded entry beside it would be a duplicate key js-yaml rejects
        val keptAsSource = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                "entry"("key" to "title", "type" to "verbatim") { +" \"v1\n  a\"\n" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { +"B" }
            }
            "h1" { +"Heading" }
        }
        val nested = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"N" }
                }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { +"B" }
            }
            "h1" { +"Heading" }
        }

        // when
        val keptAsSourceOutput = keptAsSource.ensureFrontmatterTitle()
        val nestedOutput = nested.ensureFrontmatterTitle()

        // then
        val expected = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { +"B" }
            }
            "h1" { +"Heading" }
        }
        keptAsSourceOutput sameAs expected
        nestedOutput sameAs expected
    }

    @Test
    fun `should drop a usable title entry a later nested one supersedes`() = runTest {
        // given — `title: A\ntitle:\n  en: N`: a later-wins reader reads the
        // mapping, so does wrapInHtmlDocument read no title
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"A" }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"N" }
                }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then — the nested value is content, so no title is derived
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") {
                    "entry"("key" to "en") { +"N" }
                }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should trim invisible format chars at the edges of the derived title`() = runTest {
        // given
        val input = semanticEvents {
            "h1" { +"\u200BHeading\uFEFF" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"\u200BHeading\uFEFF" }
        }
    }

    @Test
    fun `should not derive a title from an invisible h1`() = runTest {
        // given — a zero-width space shows nothing
        val input = semanticEvents {
            "h1" { +"\u200B" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "h1" { +"\u200B" }
        }
    }

    @Test
    fun `should treat a zero-width title entry as blank`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"\u200B" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should treat a title entry of blank-rendering letters as blank`() = runTest {
        // given — a Hangul filler is a letter, yet shows nothing
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"\u3164" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should keep a non-breaking space before the frontmatter as content`() = runTest {
        // given — NBSP is content in HTML, so the frontmatter does not open
        // the stream
        val input = semanticEvents {
            +"\u00A0"
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            +"\u00A0"
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should derive a title past a non-breaking space before the h1`() = runTest {
        // given — an `&nbsp;` spacer only stops a frontmatter following it
        // from opening the stream; a synthesized one goes first anyway
        val input = semanticEvents {
            +"\u00A0"
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            +"\u00A0"
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should derive a title past a non-breaking space between the frontmatter and the h1`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            +"\u00A0"
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
                "entry"("key" to "author") { +"Alice" }
            }
            +"\u00A0"
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should drop empty title entries when the h1 yields no title`() = runTest {
        // given — duplicate keys make js-yaml reject the whole front matter
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "author") { +"Alice" }
                "entry"("key" to "title") { }
            }
            "h1" { }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { }
        }
    }

    @Test
    fun `should drop empty title entries when no h1 follows`() = runTest {
        // given
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "Title") { }
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "author") { +"Alice" }
            }
            "p" { +"Body." }
        }
    }

    @Test
    fun `should drop a frontmatter left empty by dropping its empty title entries`() = runTest {
        // given — an empty frontmatter renders as `---` twice, which parses
        // back as two thematic breaks
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title", "type" to "null") { }
                "entry"("key" to "Title") { }
            }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "p" { +"Body." }
        }
    }


    @Test
    fun `should drop a frontmatter arriving empty when no title can be derived`() = runTest {
        // given — it renders as `---` twice all the same, which parses back
        // as two thematic breaks
        val input = semanticEvents {
            "frontmatter" {
                +"\n"
            }
            "p" { +"Body." }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "p" { +"Body." }
        }
    }

    @Test
    fun `should round-trip Markdown whose front matter holds only a null title`() = runTest {
        // given
        val markdown = "---\ntitle:\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs "Body."
    }

    @Test
    fun `should keep a leading empty title entry that a verbatim line follows`() = runTest {
        // given — dropping the entry would make the verbatim line the first
        // one, which front matter detection rejects: the block would parse
        // back as a thematic break and a paragraph
        val markdown = "---\ntitle:\nfoo bar baz\nx: y\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs markdown
    }

    @Test
    fun `should move a usable title variant ahead of a verbatim line following a dropped empty title`() = runTest {
        // given
        val markdown = "---\ntitle:\nfoo bar baz\nTitle: Real\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs "---\ntitle: Real\nfoo bar baz\n---\n\nBody."
    }

    @Test
    fun `should keep a frontmatter led by empty title entries and a verbatim line a front matter on re-parse`() = runTest {
        // given
        val markdown = "---\ntitle: \"\"\nTitle:\n? complex\nx: y\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs "---\ntitle: \"\"\n? complex\nx: y\n---\n\nBody."
    }

    @Test
    fun `should derive no title beside a title line outside the YAML subset`() = runTest {
        // given — the multi-line quoted title is kept as source, yet readers
        // read it: deriving one would make a duplicate key
        val markdown = "---\ntitle: \"A long\n  title\"\nx: y\n---\n\n# Heading"

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs markdown
    }

    @Test
    fun `should keep a title variant continued on indented lines as content`() = runTest {
        // given — readers join the continuation lines into the value, which
        // the YAML subset keeps verbatim, so the variant's title is unknown
        val markdown = "---\nfoo: a\nTitle: x\n  cont\n  more\ntitle: Real\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs markdown
    }

    @Test
    fun `should keep the continuation lines of a verbatim line after a title entry`() = runTest {
        // given — the indented line continues `bar`, whose value is outside
        // the YAML subset, not the title entry dropped before it
        val markdown = "---\nfoo: a\nTitle:\nbar: [a:, b]\n  x\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs "---\nfoo: a\nbar: [a:, b]\n  x\n---\n\nBody."
    }

    @Test
    fun `should respell a usable title quoted with indentation and a trailing newline`() = runTest {
        // given — a decoded quoted scalar (`Title: " Hello\n"`) of the shape a
        // verbatim line has, which is known all the same
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "Title") { +" Hello\n" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +" Hello\n" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should derive no title beside a title line outside the YAML subset once adjacent text merges`() = runTest {
        // given — the multi-line quoted title follows a line that is no
        // entry; merged with it into one text event, it would hide the title
        // key, and a derived title would make a duplicate key js-yaml rejects
        val markdown = "---\nfoo: a\n? complex\ntitle: \"A long\n  title\"\n---\n\n# Heading"

        // when
        val output = flowOf(markdown).parse().mergeAdjacentText().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs markdown
    }

    @Test
    fun `should drop an empty title before an entry whose value is outside the YAML subset`() = runTest {
        // given — the entry keeps the front matter detectable on re-parse
        val markdown = "---\nTitle:\nbar: [a:, b]\n---\n\nBody."

        // when
        val output = flowOf(markdown).parse().ensureFrontmatterTitle().renderMarkdown()

        // then
        output sameAs "---\nbar: [a:, b]\n---\n\nBody."
    }

    @Test
    fun `should treat a title entry of control chars as blank`() = runTest {
        // given — a next line char or a C0 control shows nothing, and the
        // title read back from `<title>` would be empty
        val input = semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"\u0085\u0001" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Heading" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should judge the title entries of a frontmatter the stream ends inside`() = runTest {
        // given — a broken upstream contract: neither the last entry nor the
        // frontmatter is closed, yet wrapInHtmlDocument reads the open entry.
        // Built from raw events on purpose: the balanced builders cannot
        // express an unclosed mark.
        val input = flowOf(
            SemanticEvent.Mark(name = "frontmatter", isTagged = false),
            SemanticEvent.Mark(name = "entry", isTagged = false, attributes = mapOf("key" to "title", "type" to "null")),
            SemanticEvent.Unmark(name = "entry", isTagged = false),
            SemanticEvent.Mark(name = "entry", isTagged = false, attributes = mapOf("key" to "Title")),
            SemanticEvent.Text("Hello"),
        )

        // when
        val output = input.ensureFrontmatterTitle()

        // then — closed, so the stream stays balanced
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
        }
    }

    @Test
    fun `should close an entry the stream ends inside before moving it to the first title slot`() = runTest {
        // given — a broken upstream contract: the usable title variant is
        // left open; it moves ahead of the verbatim line, which must stay
        // outside it. Built from raw events on purpose: the balanced builders
        // cannot express an unclosed mark.
        val input = flowOf(
            SemanticEvent.Mark(name = "frontmatter", isTagged = false),
            SemanticEvent.Mark(name = "entry", isTagged = false, attributes = mapOf("key" to "title", "type" to "null")),
            SemanticEvent.Unmark(name = "entry", isTagged = false),
            SemanticEvent.Text("foo bar baz\n"),
            SemanticEvent.Mark(name = "entry", isTagged = false, attributes = mapOf("key" to "Title")),
            SemanticEvent.Text("Real"),
        )

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Real" }
                +"foo bar baz\n"
            }
        }
    }

    @Test
    fun `should close the marks a crossed h1 leaves open by name`() = runTest {
        // given — a broken upstream contract: an unmark matching no open
        // mark closes nothing, so the marks left open still get their own
        // closers. Raw events on purpose: the builders cannot express it.
        val input = flowOf(
            SemanticEvent.Mark(name = "h1", isTagged = false),
            SemanticEvent.Mark(name = "em", isTagged = false),
            SemanticEvent.Text("Hello"),
            SemanticEvent.Unmark(name = "strong", isTagged = false),
        )

        // when
        val output = input.ensureFrontmatterTitle().toList()

        // then
        assert(
            output.drop(output.indexOfFirst { it is SemanticEvent.Mark && it.name == "h1" }) == listOf(
                SemanticEvent.Mark(name = "h1", isTagged = false),
                SemanticEvent.Mark(name = "em", isTagged = false),
                SemanticEvent.Text("Hello"),
                SemanticEvent.Unmark(name = "strong", isTagged = false),
                SemanticEvent.Unmark(name = "em", isTagged = false),
                SemanticEvent.Unmark(name = "h1", isTagged = false),
            )
        )
    }

    @Test
    fun `should close an h1 the stream ends inside`() = runTest {
        // given — a broken upstream contract; built from raw events on
        // purpose, as the balanced builders cannot express an unclosed mark
        val input = flowOf(
            SemanticEvent.Mark(name = "h1", isTagged = false),
            SemanticEvent.Mark(name = "em", isTagged = false),
            SemanticEvent.Text("Hello"),
        )

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            "h1" {
                "em" { +"Hello" }
            }
        }
    }

    @Test
    fun `should derive a title past invisible format chars before the h1`() = runTest {
        // given — a byte order mark or a zero-width space shows nothing, as
        // in a title
        val input = semanticEvents {
            +"\uFEFF"
            +"\u200B"
            "h1" { +"Hello" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Hello" }
            }
            +"\uFEFF"
            +"\u200B"
            "h1" { +"Hello" }
        }
    }

    @Test
    fun `should collapse line-breaking whitespace in the derived title`() = runTest {
        // given — a line or paragraph separator, a vertical tab or a next
        // line char pasted into a heading would break the title's line
        val input = semanticEvents {
            "h1" { +"Foo\u2028Bar\u000BBaz\u2029\u0085Qux" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            "frontmatter" {
                "entry"("key" to "title") { +"Foo Bar Baz Qux" }
            }
            "h1" { +"Foo\u2028Bar\u000BBaz\u2029\u0085Qux" }
        }
    }

    @Test
    fun `should treat a tagged frontmatter as content`() = runTest {
        // given — a literal `<frontmatter>` tag, not front matter
        val input = semanticEvents {
            tag("frontmatter") {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }

        // when
        val output = input.ensureFrontmatterTitle()

        // then
        output sameAs semanticEvents {
            tag("frontmatter") {
                "entry"("key" to "author") { +"Alice" }
            }
            "h1" { +"Heading" }
        }
    }

    @Test
    fun `should derive the head title for parsed Markdown with a bare title key`() = runTest {
        // given
        val document = flowOf(
            """
            ---
            title:
            ---
            # Hello
            """.trimIndent()
        )

        // when
        val output = document.parse().ensureFrontmatterTitle().wrapInHtmlDocument()

        // then
        output sameAs semanticEvents {
            "html" {
                "head" {
                    "title" { +"Hello" }
                }
                "body" {
                    "h1" { +"Hello" }
                }
            }
        }
    }

}
