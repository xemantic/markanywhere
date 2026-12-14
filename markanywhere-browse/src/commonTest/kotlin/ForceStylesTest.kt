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

package com.xemantic.markanywhere.browse

import com.xemantic.kotlin.test.assert
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * The protocol behind laying out findable content before the snapshot
 * (issues #179, #185), driven by stand-ins for the CDP calls, so it runs
 * without a browser.
 */
class ForceStylesTest {

    private class Calls {
        val log = mutableListOf<String>()
        val forced = mutableListOf<Int>()
    }

    private suspend fun Calls.force(
        backendNodeIds: List<Int>,
        enableCss: suspend () -> Unit = {},
        pushNodes: suspend (List<Int>) -> List<Int> = { ids -> ids.map { it + 100 } },
    ): Boolean = forceStyles(
        backendNodeIds = backendNodeIds,
        prepareDom = { log += "getDocument" },
        pushNodes = { ids -> log += "push"; pushNodes(ids) },
        enableCss = { log += "enable"; enableCss() },
        disableCss = { log += "disable" },
        forceStyle = { nodeId -> forced += nodeId },
    )

    @Test
    fun `should force the style of every node still in the page`() = runTest {
        // given
        val calls = Calls()

        // when
        val asked = calls.force(
            backendNodeIds = listOf(1, 2, 3),
            pushNodes = { listOf(101, 0, 103) },
        )

        // then
        assert(asked)
        assert(calls.forced.sorted() == listOf(101, 103))
        assert(calls.log == listOf("getDocument", "push", "enable", "disable"))
    }

    @Test
    fun `should give up when css enable never answers`() = runTest {
        // given - a CSS.enable stalled on a stylesheet still loading
        val calls = Calls()

        // when
        val asked = calls.force(
            backendNodeIds = listOf(1, 2),
            enableCss = { awaitCancellation() },
        )

        // then - bounded, the content left as the snapshot found it, the domain disabled
        assert(!asked)
        assert(calls.forced.isEmpty())
        assert(calls.log == listOf("getDocument", "push", "enable", "disable"))
    }

    @Test
    fun `should give up when css enable fails`() = runTest {
        // given
        val calls = Calls()

        // when
        val asked = calls.force(
            backendNodeIds = listOf(1),
            enableCss = { error("CSS agent is not available") },
        )

        // then
        assert(!asked)
        assert(calls.forced.isEmpty())
    }
}
