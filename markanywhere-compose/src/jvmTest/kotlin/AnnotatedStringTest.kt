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

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.xemantic.kotlin.test.assert
import com.xemantic.markanywhere.parse.parse
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AnnotatedStringTest {

    private suspend fun content(markdown: String): InlineContent =
        (flowOf(markdown).parse().toMarkanywhereDocument().blocks.single() as Paragraph).content

    @Test
    fun `should style spans and link over the same offsets as the text`() = runComposeUiTest {
        // given
        val content = content("a *em* **b** [l](u) `c`")
        lateinit var style: MarkanywhereStyle
        setContent { MaterialTheme { style = MarkanywhereDefaults.style() } }

        // when
        val text = content.toAnnotatedString(style, onLinkClick = null)

        // then
        assert(text.text == "a em b l c")
        val styles = text.spanStyles.map { text.text.substring(it.start, it.end) to it.item }
        assert(styles.any { (range, item) -> range == "em" && item.fontStyle == FontStyle.Italic })
        assert(styles.any { (range, item) -> range == "b" && item.fontWeight == FontWeight.Bold })
        assert(styles.any { (range, item) -> range == "c" && item == style.inlineCode })
        val links = text.getLinkAnnotations(0, text.length)
        assert(links.size == 1)
        val link = links.single()
        assert(text.text.substring(link.start, link.end) == "l")
        assert((link.item as LinkAnnotation.Url).url == "u")
    }

    @Test
    fun `should turn an image into inline content of one character`() = runComposeUiTest {
        // given
        val content = content("x ![alt](i.png) y")
        lateinit var style: MarkanywhereStyle
        setContent { MaterialTheme { style = MarkanywhereDefaults.style() } }

        // when
        val text = content.toAnnotatedString(style, onLinkClick = null)

        // then
        assert(text.length == content.text.length)
        assert(text.getStringAnnotations(0, text.length).size == 1)
        assert(content.imagesOnly() == null)
    }

}
