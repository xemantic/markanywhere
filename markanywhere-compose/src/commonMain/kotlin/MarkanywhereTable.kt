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

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection

/**
 * The default rendering of a [Table]: a grid whose columns fit their
 * content between [MarkanywhereStyle.tableMinColumnWidth] and
 * [MarkanywhereStyle.tableMaxColumnWidth], wrapping longer text.
 *
 * When the columns do not fit the available width they give up their
 * spare width (down to the widest word, or the minimum width), and a table
 * still too wide scrolls horizontally. Cells honour their alignment; a row
 * shorter than the table (e.g. one still streaming in) is padded.
 */
@Composable
public fun MarkanywhereTable(table: Table, modifier: Modifier = Modifier) {
    val style = Markanywhere.style
    val rows = table.header + table.body
    val columns = table.columnCount
    Layout(
        modifier = modifier
            // pass the available width down as the minimum width, which the
            // horizontal scroll keeps while it lifts the maximum
            .layout { measurable, constraints ->
                val viewport = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
                val placeable = measurable.measure(constraints.copy(minWidth = viewport))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .horizontalScroll(rememberScrollState()),
        content = {
            rows.forEachIndexed { rowIndex, row ->
                for (column in 0 until columns) {
                    TableCellBox(
                        cell = row.cells.getOrNull(column),
                        isFirstRow = rowIndex == 0,
                        isFirstColumn = column == 0,
                    )
                }
            }
        }
    ) { measurables, constraints ->
        if (columns == 0) return@Layout layout(constraints.minWidth, 0) {}
        val minColumn = style.tableMinColumnWidth.roundToPx()
        val maxColumn = style.tableMaxColumnWidth.roundToPx().coerceAtLeast(minColumn)
        val cells = measurables.chunked(columns)
        val preferred = IntArray(columns) { column ->
            cells.maxOf { it[column].maxIntrinsicWidth(Constraints.Infinity) }.coerceIn(minColumn, maxColumn)
        }
        // the narrowest a column can get without breaking a word
        val narrowest = IntArray(columns) { column ->
            cells.maxOf { it[column].minIntrinsicWidth(Constraints.Infinity) }.coerceIn(minColumn, preferred[column])
        }
        val widths = fitColumns(preferred, narrowest, available = constraints.minWidth)
        val heights = cells.map { row ->
            row.indices.maxOf { column -> row[column].minIntrinsicHeight(widths[column]) }
        }
        val placeables = cells.mapIndexed { rowIndex, row ->
            row.mapIndexed { column, cell ->
                cell.measure(Constraints.fixed(widths[column], heights[rowIndex]))
            }
        }
        val width = maxOf(widths.sum(), constraints.minWidth)
        layout(width, heights.sum()) {
            var y = 0
            placeables.forEachIndexed { rowIndex, row ->
                var x = 0
                row.forEachIndexed { column, placeable ->
                    placeable.placeRelative(x, y)
                    x += widths[column]
                }
                y += heights[rowIndex]
            }
        }
    }
}

/**
 * Shrinks the [preferred] column widths toward the [narrowest] ones,
 * each in proportion to its spare width, until they fit the [available]
 * width — or are all at their narrowest.
 */
internal fun fitColumns(preferred: IntArray, narrowest: IntArray, available: Int): IntArray {
    val excess = preferred.sum() - available
    val spare = preferred.indices.sumOf { preferred[it] - narrowest[it] }
    if (excess <= 0 || spare == 0) return preferred
    val ratio = minOf(1.0, excess.toDouble() / spare)
    return IntArray(preferred.size) { column ->
        preferred[column] - ((preferred[column] - narrowest[column]) * ratio).toInt()
    }
}

@Composable
private fun TableCellBox(cell: TableCell?, isFirstRow: Boolean, isFirstColumn: Boolean) {
    val style = Markanywhere.style
    val isHeader = cell?.isHeader == true
    Box(
        modifier = Modifier
            .then(if (isHeader) Modifier.background(style.tableHeaderBackground) else Modifier)
            .drawBehind {
                // every cell draws its end and bottom edges, the first row and
                // column the outer top and start ones
                val line = style.tableBorderWidth.toPx()
                val half = line / 2
                val color = style.tableBorderColor
                val ltr = layoutDirection == LayoutDirection.Ltr
                val start = if (ltr) half else size.width - half
                val end = if (ltr) size.width - half else half
                drawLine(color, Offset(end, 0f), Offset(end, size.height), line)
                drawLine(color, Offset(0f, size.height - half), Offset(size.width, size.height - half), line)
                if (isFirstRow) drawLine(color, Offset(0f, half), Offset(size.width, half), line)
                if (isFirstColumn) drawLine(color, Offset(start, 0f), Offset(start, size.height), line)
            }
            .padding(style.tableCellPadding),
        contentAlignment = when (cell?.alignment) {
            CellAlignment.CENTER -> Alignment.TopCenter
            CellAlignment.RIGHT -> Alignment.TopEnd
            else -> Alignment.TopStart
        }
    ) {
        if (cell != null) {
            val textStyle = if (isHeader) style.text.copy(fontWeight = FontWeight.Bold) else style.text
            MarkanywhereText(
                content = cell.content,
                textStyle = textStyle.copy(
                    textAlign = when (cell.alignment) {
                        CellAlignment.CENTER -> TextAlign.Center
                        CellAlignment.RIGHT -> TextAlign.End
                        else -> TextAlign.Start
                    }
                )
            )
        }
    }
}
