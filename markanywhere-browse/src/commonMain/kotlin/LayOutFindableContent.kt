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

import dev.kdriver.cdp.domain.DOMSnapshot
import dev.kdriver.cdp.domain.dom
import dev.kdriver.core.tab.Tab
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException

/**
 * The snapshot [captureSnapshot] takes once Blink has laid out the content it
 * skips rendering though find-in-page and fragment navigation reveal it — the
 * content of an element hidden until found and of a closed `<details>` (see
 * [SnapshotDom.findableContentOutsideLayout]) — so the capture records it as
 * the page content it is (issue #179).
 *
 * Blink renders both with `content-visibility: hidden`, which skips the
 * content's style and layout, so the snapshot reports no layout for any of it
 * and the capture would record it `display:none` — downstream filters then
 * drop collapsed FAQ answers and accordion panels. Blink lays such content out
 * on its own some time after load (verified live, ~0.6–1.5 s), so whether a
 * capture met the skipped state depended on its timing.
 *
 * Asking Blink for the box model of one element of the content
 * (`DOM.getBoxModel`) has it lay out that whole skipped subtree for the next
 * snapshot (verified live, with the same verdicts as a computed-style read at
 * a fraction of its cost, issue #192), which then carries Blink's own layout
 * verdict: a `display:none` part, an `<svg>`'s `<title>`, or a nested author
 * `content-visibility: hidden` inside still lays out nothing. Forcing a node
 * lays out the skipped ancestors too, so only content whose root the snapshot
 * shows laid out (or, `display:contents`, laying out its descendants) is
 * forced, never what an author `content-visibility: hidden` around it skips;
 * a closed `<details>` nested in another one is laid out only then, so the
 * snapshot is retaken in rounds until nothing more is forced — only on a page
 * holding such content, the common one costs the single snapshot it always
 * took.
 *
 * Side effect: the forced layout stays on the page, as Blink would have laid
 * the content out itself shortly; nothing is painted or revealed by it.
 * Blink keeps the content out of the accessibility tree, so controls inside
 * it get no ref. A failure — of the forcing or of a retaken snapshot (a
 * navigation, a detached frame) — leaves the content captured as the last
 * snapshot taken finds it.
 */
internal suspend fun Tab.layOutFindableContent(
    captureSnapshot: suspend () -> DOMSnapshot.CaptureSnapshotReturn
): DOMSnapshot.CaptureSnapshotReturn = layOutFindableContent(
    captureSnapshot = captureSnapshot,
    forceLayout = { backendNodeIds -> forceLayout(backendNodeIds) },
)

/**
 * The rounds of [Tab.layOutFindableContent], separated from CDP so they can
 * be exercised without a browser: [forceLayout] reports whether it asked
 * Blink to lay out anything, the snapshot is retaken only then.
 *
 * Each round builds a [SnapshotDom] per document, and [captureEvents] builds
 * them again for the final snapshot rather than having them passed through:
 * a view is one linear pass over the snapshot's arrays, cheap next to the CDP
 * round trips of a round, and the common page takes a single round anyway.
 */
internal suspend fun layOutFindableContent(
    captureSnapshot: suspend () -> DOMSnapshot.CaptureSnapshotReturn,
    forceLayout: suspend (backendNodeIds: List<Int>) -> Boolean,
): DOMSnapshot.CaptureSnapshotReturn {
    var snapshot = captureSnapshot()
    val forced = mutableSetOf<Int>()
    repeat(MAX_LAYOUT_ROUNDS) {
        val content = snapshot.documents.indices.flatMap {
            SnapshotDom(snapshot, it).findableContentOutsideLayout(forced)
        }
        if (content.isEmpty() || !forceLayout(content)) return snapshot
        forced += content
        snapshot = try {
            captureSnapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return snapshot
        }
    }
    return snapshot
}

// a closed <details> nested this deep in others is captured as Blink found it
private const val MAX_LAYOUT_ROUNDS = 4

/**
 * Has Blink lay out each of the elements with these [backendNodeIds] (see
 * [forceLayout] with the protocol spelled out). Each call is bounded by
 * kdriver's command timeout.
 */
private suspend fun Tab.forceLayout(backendNodeIds: List<Int>): Boolean = forceLayout(
    backendNodeIds = backendNodeIds,
    // a node id exists only below a document the DOM agent handed out
    prepareDom = { dom.getDocument(depth = 0) },
    pushNodes = { ids -> dom.pushNodesByBackendIdsToFrontend(ids).nodeIds },
    layOut = { nodeId -> dom.getBoxModel(nodeId = nodeId) },
)

/**
 * The protocol of [Tab.forceLayout], separated from CDP so it can be exercised
 * without a browser: [prepareDom], one batched [pushNodes], then [layOut] for
 * each node still in the page concurrently, a failure of one ignored — Blink
 * lays out a node that has no box (`display:none`) before it reports there is
 * no box model to return, so a failure cannot be told apart from a node
 * laid out without a box. `true` when any node was asked to lay out,
 * `false` when none is in the page any more or on any other failure:
 * the findable content is
 * then captured as the snapshot finds it, without retaking a snapshot that
 * cannot have changed.
 */
internal suspend fun forceLayout(
    backendNodeIds: List<Int>,
    prepareDom: suspend () -> Unit,
    pushNodes: suspend (backendNodeIds: List<Int>) -> List<Int>,
    layOut: suspend (nodeId: Int) -> Unit,
): Boolean = try {
    prepareDom()
    val nodeIds = pushNodes(backendNodeIds).filter { it != 0 } // 0: no such node any more
    coroutineScope {
        nodeIds.map { nodeId -> async { layOutIgnoringFailure(nodeId, layOut) } }.awaitAll()
    }
    nodeIds.isNotEmpty()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

private suspend fun layOutIgnoringFailure(nodeId: Int, layOut: suspend (nodeId: Int) -> Unit) {
    try {
        layOut(nodeId)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // no box, or gone since the snapshot: captured as the snapshot finds it
    }
}
