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

import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * The default rendering of a [ListBlock]: each item's blocks next to its
 * marker — a bullet varying with the nesting level, a number, or a read-only
 * checkbox for a task.
 *
 * Markers are measured first and the content of every item starts after the
 * widest one, so numbers line up at their end (`9.` above `10.`); a marker
 * sits on the first baseline of its item, and is left out of text selection.
 */
@Composable
public fun MarkanywhereList(list: ListBlock, modifier: Modifier = Modifier) {
    val style = Markanywhere.style
    val level = LocalListLevel.current
    Layout(
        modifier = modifier,
        content = {
            list.items.forEachIndexed { index, item ->
                key(item.id) {
                    DisableSelection {
                        ListMarker(list, index, item, level)
                    }
                    CompositionLocalProvider(LocalListLevel provides level + 1) {
                        MarkanywhereBlocks(item.blocks, spacing = style.listItemSpacing)
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val gap = style.listMarkerGap.roundToPx()
        val spacing = style.listItemSpacing.roundToPx()
        val markers = measurables.filterIndexed { index, _ -> index % 2 == 0 }.map {
            it.measure(Constraints(maxWidth = constraints.maxWidth))
        }
        val markerWidth = markers.maxOfOrNull { it.width } ?: 0
        val contentConstraints = Constraints(
            maxWidth = if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - markerWidth - gap).coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
        )
        val contents = measurables.filterIndexed { index, _ -> index % 2 == 1 }.map {
            it.measure(contentConstraints)
        }
        // each item: where its marker and content go relative to its top
        val markerOffsets = IntArray(markers.size)
        val contentOffsets = IntArray(markers.size)
        val heights = IntArray(markers.size)
        markers.indices.forEach { index ->
            val markerBaseline = markers[index][FirstBaseline]
            val contentBaseline = contents[index][FirstBaseline]
            if (markerBaseline != AlignmentLine.Unspecified && contentBaseline != AlignmentLine.Unspecified) {
                val shift = contentBaseline - markerBaseline
                if (shift >= 0) markerOffsets[index] = shift else contentOffsets[index] = -shift
            }
            heights[index] = maxOf(
                markerOffsets[index] + markers[index].height,
                contentOffsets[index] + contents[index].height
            )
        }
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            markerWidth + gap + (contents.maxOfOrNull { it.width } ?: 0)
        }
        val height = heights.sum() + spacing * (heights.size - 1).coerceAtLeast(0)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = 0
            markers.indices.forEach { index ->
                val marker = markers[index]
                marker.placeRelative(markerWidth - marker.width, y + markerOffsets[index])
                contents[index].placeRelative(markerWidth + gap, y + contentOffsets[index])
                y += heights[index] + spacing
            }
        }
    }
}

@Composable
private fun ListMarker(list: ListBlock, index: Int, item: ListItem, level: Int) {
    val textStyle = Markanywhere.style.text
    when {
        item.checked != null -> CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            // read-only, so it carries no toggleable semantics of its own:
            // tell accessibility services what it shows
            Checkbox(
                checked = item.checked,
                onCheckedChange = null,
                modifier = Modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(item.checked)
                }
            )
        }
        list.ordered -> Text("${list.start + index}.", style = textStyle)
        else -> Text(BULLETS[level % BULLETS.size], style = textStyle)
    }
}

private val BULLETS = listOf("•", "◦", "▪")

// the nesting depth of lists around the current one
private val LocalListLevel = compositionLocalOf { 0 }
