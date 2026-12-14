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

/**
 * The integer [value] holds by the HTML rules for parsing integers — leading
 * [HTML whitespace][isHtmlWhitespace], an optional `-` or `+`, then at least
 * one ASCII digit, anything after the digits ignored (`1.5` is `1`, `42px` is
 * `42`) — or `null` when it holds none: no digit there, or a number that
 * overflows an [Int], which Blink fails rather than clamps. How a browser reads
 * `tabindex`, among others.
 */
public fun parseHtmlInteger(value: String): Int? {
    var index = value.indexOfFirst { !it.isHtmlWhitespace() }
    if (index < 0) return null
    val negative = value[index] == '-'
    if (negative || value[index] == '+') index++
    val start = index
    var result = 0L
    while (index < value.length && value[index] in '0'..'9') {
        result = result * 10 + (value[index] - '0')
        if (result > Int.MAX_VALUE.toLong() + 1) return null
        index++
    }
    if (index == start) return null
    val signed = if (negative) -result else result
    return if (signed in Int.MIN_VALUE..Int.MAX_VALUE) signed.toInt() else null
}

/**
 * The non-negative integer [value] holds by the HTML rules for parsing
 * non-negative integers — [parseHtmlInteger], failing for a negative number
 * (a negative zero, `-0`, is `0`) — or `null` when it holds none. How a
 * browser reads a `<select>`'s `size`, among others.
 */
public fun parseHtmlNonNegativeInteger(value: String): Int? =
    parseHtmlInteger(value)?.takeIf { it >= 0 }
