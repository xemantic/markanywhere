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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.xemantic.markanywhere.SemanticEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Holds the [document] built from a stream of semantic events, updated as
 * the stream is [consumed][consume].
 *
 * @see rememberMarkanywhereState
 */
@Stable
public class MarkanywhereState {

    /**
     * The document built so far: [MarkanywhereDocument.EMPTY] before the
     * first event, [complete][MarkanywhereDocument.isComplete] once the
     * stream has ended.
     *
     * A new snapshot is published at most once per frame, holding every event
     * that arrived since the previous one.
     */
    public var document: MarkanywhereDocument by mutableStateOf(
        value = MarkanywhereDocument.EMPTY,
        // snapshots are compared by identity: a new one always differs, and
        // the blocks inside are what Compose skips by
        policy = referentialEqualityPolicy()
    )
        private set

    /**
     * Builds the [document] from [events] until the flow completes.
     *
     * Events are applied as they arrive, but a snapshot is published once per
     * frame of the [MonotonicFrameClock] in the coroutine context (e.g. of a
     * [LaunchedEffect]), or after every batch of buffered events where there
     * is none, so a fast stream costs one recomposition per frame, not one
     * per token. Each call starts a new document.
     */
    public suspend fun consume(events: Flow<SemanticEvent>): Unit = coroutineScope {
        val builder = MarkanywhereDocumentBuilder()
        val channel = Channel<SemanticEvent>(Channel.UNLIMITED)
        // closing the channel is what the loop below waits on, so it belongs
        // in invokeOnCompletion, which runs even if the job is cancelled
        // before it ever started
        launch {
            events.collect { channel.send(it) }
        }.invokeOnCompletion { channel.close(it) }
        while (true) {
            val first = channel.receiveCatching()
            if (first.isClosed) {
                first.exceptionOrNull()?.let { throw it }
                break
            }
            builder.accept(first.getOrThrow())
            while (true) {
                builder.accept(channel.tryReceive().getOrNull() ?: break)
            }
            publish(builder.snapshot())
            awaitFrame()
        }
        builder.complete()
        publish(builder.snapshot())
    }

    private fun publish(snapshot: MarkanywhereDocument) {
        Snapshot.withMutableSnapshot { document = snapshot }
    }

}

/**
 * Remembers a [MarkanywhereState] consuming [events] for as long as it stays
 * in the composition; a new [events] flow starts a new state.
 *
 * Pass the same flow instance across recompositions — create it outside the
 * composition or [remember] it. A flow created anew on every recomposition
 * (`rememberMarkanywhereState(source.parse())` in a composable body) restarts
 * the stream each time, and since every published snapshot recomposes the
 * caller, it never gets past the first one.
 */
@Composable
public fun rememberMarkanywhereState(events: Flow<SemanticEvent>): MarkanywhereState {
    val state = remember(events) { MarkanywhereState() }
    LaunchedEffect(state) {
        state.consume(events)
    }
    return state
}

private suspend fun awaitFrame() {
    val clock = currentCoroutineContext()[MonotonicFrameClock]
    if (clock != null) clock.withFrameNanos {} else yield()
}
