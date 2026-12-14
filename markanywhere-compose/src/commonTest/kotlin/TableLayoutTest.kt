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

import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.sameAs
import com.xemantic.markanywhere.parse.parse
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class TableLayoutTest {

    @Test
    fun `should keep the preferred widths when they fit`() {
        // when
        val widths = fitColumns(intArrayOf(100, 50), intArrayOf(40, 50), available = 200)

        // then
        assert(widths.toList() == listOf(100, 50))
    }

    @Test
    fun `should shrink columns in proportion to their spare width`() {
        // when
        val widths = fitColumns(intArrayOf(200, 100, 50), intArrayOf(100, 50, 50), available = 275)

        // then
        assert(widths.toList() == listOf(150, 75, 50))
    }

    @Test
    fun `should stop shrinking at the narrowest widths`() {
        // when
        val widths = fitColumns(intArrayOf(200, 100), intArrayOf(120, 80), available = 100)

        // then
        assert(widths.toList() == listOf(120, 80))
    }

}

class FrontMatterTableTest {

    @Test
    fun `should list nested entries as dotted keys and scalar sequences joined`() = runTest {
        // given
        val source = """
            ---
            title: Hi
            author:
              name: Ada
            tags:
              - a
              - b
            links:
              - url: x
            ---
        """.trimIndent()
        val frontMatter = flowOf(source).parse().toMarkanywhereDocument().blocks.single() as FrontMatter

        // when
        val table = frontMatter.toTable()

        // then
        table.body.joinToString("\n") { row ->
            row.cells.joinToString(" = ") { it.content.text }
        } sameAs """
            title = Hi
            author.name = Ada
            tags = a, b
            links[0].url = x
        """.trimIndent()
        assert(table.header.isEmpty() && table.columnCount == 2)
    }

}
