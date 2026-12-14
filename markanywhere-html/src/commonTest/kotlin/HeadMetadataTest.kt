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

package com.xemantic.markanywhere.html

import com.xemantic.kotlin.test.assert
import kotlin.test.Test

class HeadMetadataTest {

    @Test
    fun `should hold a name whose front matter value was kept as source`() {
        // given — `title: "v1\n  a"`, a value only the readers know
        val metadata = HeadMetadata()

        // when
        metadata.addFromFrontMatter(
            FrontMatterEntry(
                key = "title",
                type = "verbatim",
                text = " \"v1\n  a\"\n",
                hasChildren = false,
                start = 1,
                end = 3
            )
        )

        // then — the name is present, as it is to a later duplicate, but
        // holds no value
        assert("Title" in metadata)
        assert(metadata["title"] == null)
        assert(!metadata.acceptsFromHtml("title", "Other"))
        assert(metadata.values.isEmpty())
        assert(!metadata.isNotEmpty())
    }

}
