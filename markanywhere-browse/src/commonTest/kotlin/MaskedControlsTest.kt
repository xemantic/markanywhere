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
 * The protocol behind the capture's masking reads (issue #185), driven by
 * stand-ins for the CDP calls, so it runs without a browser.
 */
class MaskedControlsTest {

    private class Calls {
        val log = mutableListOf<String>()
        val pushes = mutableListOf<List<Int>>()
    }

    private suspend fun Calls.read(
        backendNodeIds: List<Int>,
        prepareDom: suspend () -> Unit = {},
        enableCss: suspend () -> Unit = {},
        pushNodes: suspend (List<Int>) -> List<Int> = { ids -> ids.map { it + 100 } },
        isMaskingNode: suspend (Int) -> Boolean = { false },
    ): Set<Int> = readMaskedControls(
        backendNodeIds = backendNodeIds,
        prepareDom = { log += "getDocument"; prepareDom() },
        enableCss = { log += "enable"; enableCss() },
        disableCss = { log += "disable" },
        pushNodes = { ids -> log += "push"; pushes += ids; pushNodes(ids) },
        isMaskingNode = isMaskingNode,
    )

    @Test
    fun `should push every control's node in one batched call`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2, 3),
            isMaskingNode = { nodeId -> nodeId == 102 },
        )

        // then
        assert(masked == setOf(2))
        assert(calls.pushes == listOf(listOf(1, 2, 3)))
        assert(calls.log == listOf("getDocument", "enable", "push", "disable"))
    }

    @Test
    fun `should count a control whose node is gone as masked without reading its style`() = runTest {
        // given - the batched push answers 0 for a node no longer in the page
        val calls = Calls()
        val read = mutableListOf<Int>()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2, 3),
            pushNodes = { listOf(101, 0, 103) },
            isMaskingNode = { nodeId -> read += nodeId; false },
        )

        // then
        assert(masked == setOf(2))
        assert(read.sorted() == listOf(101, 103))
    }

    @Test
    fun `should redact every control when css enable never answers`() = runTest {
        // given - a CSS.enable stalled on a stylesheet still loading
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            enableCss = { awaitCancellation() },
        )

        // then - bounded, fail-closed, and the domain still disabled
        assert(masked == setOf(1, 2))
        assert(calls.pushes.isEmpty())
        assert(calls.log == listOf("getDocument", "enable", "disable"))
    }

    @Test
    fun `should redact every control when css enable fails`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            enableCss = { error("CSS agent is not available") },
        )

        // then
        assert(masked == setOf(1, 2))
        assert(calls.pushes.isEmpty())
        assert(calls.log.last() == "disable")
    }

    @Test
    fun `should redact every control when the document cannot be obtained`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            prepareDom = { error("Target closed") },
        )

        // then
        assert(masked == setOf(1, 2))
        assert(calls.log == listOf("getDocument"))
    }

    @Test
    fun `should redact every control when the batched push fails`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            pushNodes = { error("No node with given id found") },
        )

        // then
        assert(masked == setOf(1, 2))
        assert(calls.log.last() == "disable")
    }

    @Test
    fun `should redact every control when the push answers a different number of nodes`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            pushNodes = { listOf(101) },
        )

        // then
        assert(masked == setOf(1, 2))
    }

    @Test
    fun `should redact only the control whose style read fails`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(
            backendNodeIds = listOf(1, 2),
            isMaskingNode = { nodeId -> if (nodeId == 101) error("Node is detached") else false },
        )

        // then
        assert(masked == setOf(1))
    }

    @Test
    fun `should not touch the tab when no control needs asking`() = runTest {
        // given
        val calls = Calls()

        // when
        val masked = calls.read(backendNodeIds = emptyList())

        // then
        assert(masked.isEmpty())
        assert(calls.log.isEmpty())
    }
}
