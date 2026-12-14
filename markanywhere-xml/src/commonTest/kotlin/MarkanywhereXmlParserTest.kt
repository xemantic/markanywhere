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

package com.xemantic.markanywhere.xml

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.have
import com.xemantic.kotlin.test.should
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.flow.mergeAdjacentText
import com.xemantic.markanywhere.flow.semanticEvents
import com.xemantic.markanywhere.test.sameAs
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * Runs the whole [XmlParserTest] conformance suite against the multiplatform
 * parser — on every target the module is built for — and adds what the contract
 * leaves to the implementation: how much of a document violating a constraint
 * about its structure, rather than about its markup, is still read.
 */
class MarkanywhereXmlParserTest : XmlParserTest() {

    override val parser: XmlParser = MarkanywhereXmlParser()

    @Test
    fun `should stop reading XML parsed out of another parse without disturbing it`() = runTest {
        // given — the inner document escapes a malformed one, as an RSS
        // description escapes its HTML, and every inner event reaches the outer
        // parser as a chunk
        val inner = MarkanywhereXmlParser().parse(flowOf("<a>&lt;b&gt;&lt;/c&gt;</a>"))
            .map { event -> (event as? SemanticEvent.Text)?.text ?: "" }

        // when — the outer read stops at `</c>`, while the inner one is still
        // emitting: its abort must end the inner parse too, not be caught there
        val events = parser.parse(inner).toList()

        // then
        events should {
            have(markNames() == listOf("b"))
            have(isBalanced())
        }
    }

    @Test
    fun `DIVERGENCE - should read a fragment holding more than one root element`() = runTest {
        // when — a fragment is what markanywhere is usually handed, so the
        // one-root rule is not enforced
        val events = parse("<a/><b>text</b>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { }
            "b" { +"text" }
        }
    }

    @Test
    fun `DIVERGENCE - should read text standing outside any element`() = runTest {
        // when
        val events = parse("before<a/>after")

        // then
        events sameAs semanticEvents(tagged = true) {
            +"before"
            "a" { }
            +"after"
        }
    }

    @Test
    fun `DIVERGENCE - should keep whitespace continuing text outside any element across chunks`() = runTest {
        // when — split right before the space, so that the chunk ending in
        // `foo` has already flushed it when the space arrives
        val beforeElement = parser.parse(flowOf("foo", " <a/>")).mergeAdjacentText()
        val atEnd = parser.parse(flowOf("foo", " ")).mergeAdjacentText()

        // then — the same text the document read as one chunk yields
        beforeElement sameAs semanticEvents(tagged = true) {
            +"foo "
            "a" { }
        }
        atEnd sameAs semanticEvents(tagged = true) {
            +"foo "
        }
    }

    @Test
    fun `DIVERGENCE - should drop whitespace between markup outside any element after text`() = runTest {
        // when — the line break after the comment stands between markup, like
        // the prolog's, although text was read before it
        val events = parse("x\n<!-- c -->\n<a/>\n<!-- d -->\n")

        // then
        events sameAs semanticEvents(tagged = true) {
            +"x\n"
            "a" { }
        }
    }

    @Test
    fun `DIVERGENCE - should keep whitespace written as character data outside any element`() = runTest {
        // when — a reference or a CDATA section is character data, not layout
        val events = parse("&#32;<a/><![CDATA[ ]]>")

        // then
        events sameAs semanticEvents(tagged = true) {
            +" "
            "a" { }
            +" "
        }
    }

    @Test
    fun `DIVERGENCE - should drop whitespace around an empty CDATA section outside any element`() = runTest {
        // when — a section holding no character data stands between the line
        // breaks as a comment would
        val events = parse("<a/>\n<![CDATA[]]>\n<b/>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { }
            "b" { }
        }
    }

    @Test
    fun `DIVERGENCE - should read whitespace around character data outside any element however it is written`() = runTest {
        // given — the same character written literally, as a reference and in
        // a CDATA section: the whitespace around it continues the same text
        val documents = listOf(
            "<a/>\n \n<b/>",
            "<a/>\n&#160;\n<b/>",
            "<a/>\n<![CDATA[ ]]>\n<b/>"
        )

        documents.forEach { document ->
            // when
            val events = parse(document)

            // then
            events sameAs semanticEvents(tagged = true) {
                "a" { }
                +"\n \n"
                "b" { }
            }
        }
    }

    @Test
    fun `should stop at a high surrogate the document ends with`() = runTest {
        // given — built at runtime: Kotlin/JS writes a lone surrogate in a
        // string literal as U+FFFD, a character XML allows
        val high = Char(0xD83D)

        // when — cut short or followed by more text, the unpaired half ends
        // the read the same way
        val truncated = parse("<a>x$high").toList()
        val followed = parse("<a>x${high}y</a>").toList()

        // then
        assert(truncated == followed)
        truncated.asFlow() sameAs semanticEvents(tagged = true) {
            "a" { +"x" }
        }
    }

    @Test
    fun `should stop reading a reference longer than any which resolves`() = runTest {
        // given — a source which never ends the reference it started
        val endless = flow {
            emit("<a>x&")
            repeat(1_000) { emit("b") }
            error("the reference was read to the end")
        }

        // when
        val events = parser.parse(endless).mergeAdjacentText()

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"x" }
        }
    }

    @Test
    fun `DIVERGENCE - should bound the whitespace held outside any element`() = runTest {
        // when — only what follows the run tells whether it is layout
        val events = parse("<a/>" + " ".repeat(100_000) + "y").toList()

        // then — truncated, yet still separating the text from the element
        val text = (events.last() as SemanticEvent.Text).text
        assert(text.length < 100_000)
        assert(text.startsWith(" ") && text.endsWith(" y"))
    }

    @Test
    fun `should keep the text read before a literal character XML does not allow`() = runTest {
        // when
        val events = parse("<a>x\u0000y</a>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"x" }
        }
    }

    @Test
    fun `should keep the right brackets read of a CDATA section cut short`() = runTest {
        // when — the stream ends where the brackets may yet have ended the section
        val events = parse("<a><![CDATA[x]]")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"x]]" }
        }
    }

    @Test
    fun `DIVERGENCE - should keep the last value of a repeated attribute`() = runTest {
        // when — a repeated attribute makes a document invalid, but leaves no
        // doubt about what was written
        val events = parse("""<a href="/first" href="/second"/>""")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a"("href" to "/second") { }
        }
    }

    @Test
    fun `DIVERGENCE - should report a repeated attribute where its kept value was written`() = runTest {
        // when
        val events = parse("""<a x="1" y="2" x="3"/>""").toList()

        // then — attributes stay in document order, the discarded value's
        // position going with it
        val mark = events.first() as SemanticEvent.Mark
        assert(mark.attributes.toList() == listOf("y" to "2", "x" to "3"))
    }

    @Test
    fun `should keep the text read before the end of a CDATA section in content`() = runTest {
        // when — of three brackets only the last two can be the `]]>`
        val events = parse("<a>x]]]>y</a>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"x]" }
        }
    }

    @Test
    fun `should read right brackets in content which end nothing`() = runTest {
        // when — split so that the brackets wait for the next chunk
        val events = parser.parse(flowOf("<a>]] ]", "]", "x]]</a>]")).mergeAdjacentText()

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"]] ]]x]]" }
            +"]"
        }
    }

    @Test
    fun `should read a comment holding markup-like content`() = runTest {
        // when — everything up to the `-->` is comment, a single dash included
        val events = parse("<a><!-- <b/> & - text --></a>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { }
        }
    }

    @Test
    fun `should read a right bracket ending a CDATA section as its content`() = runTest {
        // when — the `]]>` is the last three characters, the first `]` content
        val events = parse("<a><![CDATA[x]]]></a>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"x]" }
        }
    }

    @Test
    fun `DIVERGENCE - should read an XML declaration of a later 1 dot x version`() = runTest {
        // when — XML 1.0 (fifth edition) lets a 1.0 processor read any `1.x`
        // document as 1.0; the JDK's StAX rejects every version but `1.0`
        val events = parse("<?xml version=\"1.1\"?><a/>")

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { }
        }
    }

    @Test
    fun `should report the preface of a DOCTYPE it stops at`() = runTest {
        // given — character data before a DOCTYPE, after which the read stops
        // (StaxXmlParser stops at any character data before the root, and so
        // reports nothing)
        val prefaces = listOf(
            "Here it is: " to "Here it is: ",
            "&amp;" to "&",
            "<![CDATA[x]]>" to "x",
            "]]" to "]]"
        )

        prefaces.forEach { (preface, text) ->
            // when
            val events = parse("$preface<!DOCTYPE a><a>x</a>").toList()

            // then
            assert((preface to events) == (preface to listOf(SemanticEvent.Text(text))))
        }
    }

    @Test
    fun `DIVERGENCE - should skip a DOCTYPE whose internal subset holds brackets in a comment and an instruction`() = runTest {
        // when — a `]` followed by `>` inside a comment or an instruction ends
        // nothing. The JDK's StAX, with DTD support off, ends the DOCTYPE at the
        // first such pair and rejects the rest as content in the prolog, which
        // is why this is asserted here rather than in the shared suite.
        val events = parse(
            """<!DOCTYPE a [<!-- ] > --><?pi ] >?>]><a>text</a>"""
        )

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"text" }
        }
    }

    @Test
    fun `should skip a DOCTYPE holding an internal subset`() = runTest {
        // when — neither the `>` of the element declaration nor the one in the
        // system literal ends the DOCTYPE
        val events = parse(
            """<!DOCTYPE a SYSTEM "a>b.dtd" [<!ELEMENT a (#PCDATA)>]><a>text</a>"""
        )

        // then
        events sameAs semanticEvents(tagged = true) {
            "a" { +"text" }
        }
    }

}
