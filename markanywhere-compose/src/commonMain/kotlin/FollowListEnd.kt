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

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Keeps the end of a lazy list in view while [content] grows, e.g. a
 * [MarkanywhereDocument] streaming into the list's last items.
 *
 * Following stops when the user scrolls back and resumes once they scroll
 * to the end again, so reading earlier content is never interrupted. The
 * list is scrolled to its very end, not to the start of its last item, which
 * matters once that item is taller than the viewport.
 *
 * @param content any value that changes as the list's content grows,
 *   typically the document being rendered.
 */
@Composable
public fun FollowListEnd(listState: LazyListState, content: Any?) {
    val currentContent by rememberUpdatedState(content)
    var following by remember(listState) { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress && listState.lastScrolledBackward }.collect { back ->
            if (back) following = false
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.collect { canScrollForward ->
            if (!canScrollForward) following = true
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { currentContent }.collectLatest {
            if (following) listState.scrollToEnd()
        }
    }
}

private suspend fun LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    // an offset past the end of the last item: the list stops at its end
    scrollToItem(last, scrollOffset = Int.MAX_VALUE / 2)
}
