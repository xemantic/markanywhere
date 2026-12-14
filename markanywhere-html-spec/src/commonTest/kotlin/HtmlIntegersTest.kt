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

package com.xemantic.markanywhere.html.spec

import com.xemantic.kotlin.test.assert
import kotlin.test.Test

class HtmlIntegersTest {

    @Test
    fun `should parse an integer by its leading digits after whitespace and a sign`() {
        // given
        val values = listOf("5", " \t\n\r\u000C12", "+3", "-7", "1.5", "42px", "007", "-0")

        // when
        val parsed = values.map { parseHtmlInteger(it) }

        // then
        assert(parsed == listOf(5, 12, 3, -7, 1, 42, 7, 0))
    }

    @Test
    fun `should not parse an integer without digits after whitespace and a sign`() {
        // given - NBSP is no HTML whitespace, and the sign may not be repeated
        val values = listOf("", " ", "x1", "+", "-", "+-1", " -x", " 1", "- 1")

        // when
        val parsed = values.map { parseHtmlInteger(it) }

        // then
        assert(parsed == values.map { null })
    }

    @Test
    fun `should not parse an integer that overflows`() {
        // given - Blink fails the parse rather than clamp it
        val values = listOf("2147483648", "99999999999", "-2147483649")

        // when
        val parsed = values.map { parseHtmlInteger(it) }

        // then
        assert(parsed == values.map { null })
        assert(parseHtmlInteger("2147483647") == Int.MAX_VALUE)
        assert(parseHtmlInteger("-2147483648") == Int.MIN_VALUE)
        assert(parseHtmlInteger("0000000000000000000001") == 1)
    }

    @Test
    fun `should parse a non-negative integer, a negative zero included`() {
        // given
        val values = listOf(" +1", "0", "-0", "-00", "3 items", "-1", "-5", "x", "99999999999")

        // when
        val parsed = values.map { parseHtmlNonNegativeInteger(it) }

        // then
        assert(parsed == listOf(1, 0, 0, 0, 3, null, null, null, null))
    }

}
