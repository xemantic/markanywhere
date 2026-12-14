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

package com.xemantic.markanywhere.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.xemantic.kotlin.test.assert
import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.parse.parse
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class MarkanywhereUiTest {

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        MaterialTheme(content = content)
    }

    private suspend fun document(markdown: String) = flowOf(markdown).parse().toMarkanywhereDocument()

    @Composable
    private fun Answer(tokens: Flow<String>) {
        val events = remember(tokens) { tokens.parse() }
        Markanywhere(events)
    }

    @Test
    fun `should render the README example`() = runComposeUiTest {
        // given
        val tokens = flowOf("# Hello\n\n", "A *streaming* ", "parser.")

        // when
        setContent { Themed { Answer(tokens) } }

        // then
        onNode(isHeading).assertExists()
        onNodeWithText("Hello").assertExists()
        onNodeWithText("A streaming parser.").assertExists()
    }

    @Test
    fun `should render the text of every block`() = runComposeUiTest {
        // given
        val document = document(
            """
            # Title

            Some *text*.

            - item

            | a | b |
            |---|---|
            | 1 |

            ```
            code
            ```

            > quoted
            """.trimIndent()
        )

        // when
        setContent { Themed { Markanywhere(document) } }

        // then
        listOf("Title", "Some text.", "item", "a", "b", "1", "code", "quoted").forEach {
            onNodeWithText(it).assertExists()
        }
        onNode(isHeading).assertExists()
    }

    @Test
    fun `should report a clicked link within selectable text`() = runComposeUiTest {
        // given
        val document = document("[docs](https://example.com/docs)")
        val clicked = mutableListOf<String>()

        // when
        setContent {
            Themed {
                Markanywhere(document, selectable = true, onLinkClick = { clicked += it })
            }
        }
        onNodeWithText("docs").performClick()

        // then
        assert(clicked == listOf("https://example.com/docs"))
    }

    @Test
    fun `should report a clicked link within text that is not selectable`() = runComposeUiTest {
        // given
        val document = document("[docs](https://example.com/docs)")
        val clicked = mutableListOf<String>()

        // when
        setContent {
            Themed {
                Markanywhere(document, selectable = false, onLinkClick = { clicked += it })
            }
        }
        onNodeWithText("docs").performClick()

        // then
        assert(clicked == listOf("https://example.com/docs"))
    }

    @Test
    fun `should use the latest link click handler`() = runComposeUiTest {
        // given
        val document = document("[docs](u)")
        val first = mutableListOf<String>()
        val second = mutableListOf<String>()
        var handler by mutableStateOf<(String) -> Unit>({ first += it })
        setContent { Themed { Markanywhere(document, onLinkClick = handler) } }

        // when
        handler = { second += it }
        waitForIdle()
        onNodeWithText("docs").performClick()

        // then
        assert(first.isEmpty())
        assert(second == listOf("u"))
    }

    @Test
    fun `should render task items as checkboxes`() = runComposeUiTest {
        // given
        val document = document("- [x] done\n- [ ] todo")

        // when
        setContent { Themed { Markanywhere(document) } }

        // then
        val checkboxes = onAllNodes(isToggleable())
        checkboxes.assertCountEquals(2)
        checkboxes[0].assertIsOn()
        checkboxes[1].assertIsOff()
    }

    @Test
    fun `should render a streamed document as the events arrive`() = runComposeUiTest {
        // given
        val events = Channel<SemanticEvent>(Channel.UNLIMITED)
        val flow = events.consumeAsFlow()
        setContent { Themed { Markanywhere(flow) } }

        // when
        events.send(SemanticEvent.Mark("p"))
        events.send(SemanticEvent.Text("Hello"))
        waitForIdle()

        // then
        onNodeWithText("Hello").assertExists()

        // when
        events.send(SemanticEvent.Text(" world"))
        events.send(SemanticEvent.Unmark("p"))
        events.close()
        waitForIdle()

        // then
        onNodeWithText("Hello world").assertExists()
    }

    @Test
    fun `should compose a closed block once while the document grows`() = runComposeUiTest {
        // given
        val compositions = mutableMapOf<Int, Int>()
        val components = MarkanywhereComponents.Default.copy(
            paragraph = { paragraph ->
                SideEffect { compositions[paragraph.id] = (compositions[paragraph.id] ?: 0) + 1 }
                MarkanywhereParagraph(paragraph)
            }
        )
        val events = Channel<SemanticEvent>(Channel.UNLIMITED)
        val flow = events.consumeAsFlow()
        val state = MarkanywhereState()
        setContent {
            LaunchedEffect(Unit) { state.consume(flow) }
            Themed { Markanywhere(state.document, components = components) }
        }

        // when
        val atClose = mutableMapOf<Int, Int>()
        repeat(20) { index ->
            events.send(SemanticEvent.Mark("p"))
            events.send(SemanticEvent.Text("paragraph $index"))
            waitForIdle()
            events.send(SemanticEvent.Text(" grows"))
            waitForIdle()
            events.send(SemanticEvent.Unmark("p"))
            waitForIdle()
            val id = state.document.blocks.last().id
            atClose[id] = compositions.getValue(id)
        }

        // then
        assert(atClose.size == 20)
        // composed while it grew, then never again while 19 others did
        assert(compositions == atClose)
        assert(compositions.values.all { it <= 3 })
        onNodeWithText("paragraph 19 grows").assertExists()
    }

    @Test
    fun `should keep showing highlighted code while the code block grows`() = runComposeUiTest {
        // given
        val highlighted = mutableListOf<String>()
        val components = MarkanywhereComponents.Default.copy(
            codeHighlighter = { code, language ->
                highlighted += "$language:$code"
                AnnotatedString(code)
            }
        )
        val events = Channel<SemanticEvent>(Channel.UNLIMITED)
        val flow = events.consumeAsFlow()
        setContent { Themed { Markanywhere(flow, components = components) } }

        // when
        events.send(SemanticEvent.Mark("pre"))
        events.send(SemanticEvent.Mark("code", attributes = mapOf("class" to "language-kotlin")))
        events.send(SemanticEvent.Text("val x"))
        waitForIdle()
        events.send(SemanticEvent.Text(" = 1"))
        waitForIdle()

        // then
        onNodeWithText("val x = 1").assertExists()
        assert(highlighted.last() == "kotlin:val x = 1")
    }

    @Test
    fun `should follow the end of a lazy list while a document streams into it`() = runComposeUiTest {
        // given
        val events = Channel<SemanticEvent>(Channel.UNLIMITED)
        val flow = events.consumeAsFlow()
        var canScrollForward = true
        setContent {
            Themed {
                val state = rememberMarkanywhereState(flow)
                val listState = rememberLazyListState()
                FollowListEnd(listState, state.document)
                ProvideMarkanywhere {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.width(300.dp).height(200.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        markanywhere(state.document)
                    }
                }
                SideEffect { canScrollForward = listState.canScrollForward }
            }
        }

        // when
        repeat(40) { index ->
            events.send(SemanticEvent.Mark("p"))
            events.send(SemanticEvent.Text("line $index"))
            events.send(SemanticEvent.Unmark("p"))
            waitForIdle()
        }

        // then
        onNodeWithText("line 39").assertExists()
        onAllNodesWithText("line 0").assertCountEquals(0)
        assert(!canScrollForward)
    }

}
