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
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * The protocol behind laying out findable content before the snapshot
 * (issues #179, #185, #192), driven by stand-ins for the CDP calls, so it
 * runs without a browser.
 */
class ForceLayoutTest {

    @Test
    fun `should lay out every node still in the page`() = runTest {
        // given
        val log = mutableListOf<String>()
        val laidOut = mutableListOf<Int>()

        // when
        val forced = forceLayout(
            backendNodeIds = listOf(1, 2, 3),
            prepareDom = { log += "getDocument" },
            pushNodes = { log += "push"; listOf(101, 0, 103) },
            layOut = { laidOut += it },
        )

        // then
        assert(forced)
        assert(laidOut.sorted() == listOf(101, 103))
        assert(log == listOf("getDocument", "push"))
    }

    @Test
    fun `should lay out the other nodes when one has no box to report`() = runTest {
        // given - Blink lays out a display:none node too, then reports no box model
        val laidOut = mutableListOf<Int>()

        // when
        val forced = forceLayout(
            backendNodeIds = listOf(1, 2),
            prepareDom = {},
            pushNodes = { ids -> ids.map { it + 100 } },
            layOut = { nodeId ->
                if (nodeId == 101) error("Could not compute box model.")
                laidOut += nodeId
            },
        )

        // then
        assert(forced)
        assert(laidOut == listOf(102))
    }

    @Test
    fun `should report nothing forced when no node is in the page any more`() = runTest {
        // given
        val laidOut = mutableListOf<Int>()

        // when
        val forced = forceLayout(
            backendNodeIds = listOf(1, 2),
            prepareDom = {},
            pushNodes = { listOf(0, 0) },
            layOut = { laidOut += it },
        )

        // then - no snapshot is retaken for a layout nothing changed
        assert(!forced)
        assert(laidOut.isEmpty())
    }

    @Test
    fun `should report nothing forced when the nodes cannot be pushed`() = runTest {
        // given
        val laidOut = mutableListOf<Int>()

        // when
        val forced = forceLayout(
            backendNodeIds = listOf(1),
            prepareDom = {},
            pushNodes = { error("Document needs to be requested first") },
            layOut = { laidOut += it },
        )

        // then
        assert(!forced)
        assert(laidOut.isEmpty())
    }
}
