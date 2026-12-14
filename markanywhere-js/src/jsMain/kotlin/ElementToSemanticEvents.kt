/*
 * Copyright 2025-2026 Kazimierz Pogoda / Xemantic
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

package com.xemantic.markanywhere.js

import com.xemantic.markanywhere.SemanticEvent
import com.xemantic.markanywhere.dump.AccessibilityAnnotations
import com.xemantic.markanywhere.dump.FormControlState
import com.xemantic.markanywhere.dump.captureFormControl
import com.xemantic.markanywhere.dump.hasLiveFormState
import com.xemantic.markanywhere.dump.isMaskingTextSecurity
import com.xemantic.markanywhere.dump.isUserScrollable
import com.xemantic.markanywhere.dump.readsMaskedState
import com.xemantic.markanywhere.dump.selectValue
import com.xemantic.markanywhere.dump.withoutCaptureAnnotations
import com.xemantic.markanywhere.flow.SemanticEventScope
import com.xemantic.markanywhere.flow.semanticEvents
import kotlinx.coroutines.flow.Flow
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.Text
import org.w3c.dom.asList

/**
 * Captures the DOM subtree rooted at this [Element] as a [Flow] of [SemanticEvent]s.
 *
 * Form controls are captured as they are *now* — the value typed into them,
 * the box ticked, the option chosen — and a control the page marks as secret
 * has its value left out, by the rules `CapturePage` in `markanywhere-browse`
 * applies too (see [captureFormControl]), so both captures agree.
 *
 * The walk records no layout and stamps no capture format: unmarked, the
 * stream reads as never captured — every element by the UA default of its
 * tag — since it carries no annotation only the CDP capture writes, the
 * page's own `data-markanywhere-*` attributes being dropped
 * ([withoutCaptureAnnotations]). The one verdict it does record is shared
 * with the CDP capture: a scroll container a user can scroll
 * ([AccessibilityAnnotations.SCROLLABLE]), which a browser makes focusable.
 */
public fun Element.toSemanticEvents(): Flow<SemanticEvent> = semanticEvents(
    tagged = true
) {
    flowElement(
        element = this@toSemanticEvents
    )
}

private suspend fun SemanticEventScope.flowElement(
    element: Element
) {

    val tagName = element.localName

    val markupAttributes = element.attributeMap()

    val control = if (hasLiveFormState(tagName)) {
        captureFormControl(tagName, markupAttributes, element.formControlState(markupAttributes))
    } else null
    val captured = control?.attributes ?: markupAttributes
    val attributes =
        if (element.isUserScrollable()) captured + (AccessibilityAnnotations.SCROLLABLE to "true")
        else captured
    // a <textarea>'s children are only the default value from the markup
    val replacementText = control?.text

    tag(name = tagName, attributes) {
        if (replacementText != null) {
            if (replacementText.isNotEmpty()) +replacementText
        } else flowChildren(element)
    }

}

private suspend fun SemanticEventScope.flowChildren(
    element: Element
) {
    // A frame's document belongs inside the element that embeds it, the way a
    // screen reader reads an iframe — its content is part of the same
    // accessibility tree, not a separate page. It is not reachable through
    // `childNodes` (the frame holds a whole separate document), so it is
    // descended explicitly, and only when same-origin: `contentDocument` is
    // `null` for a cross-origin frame by the same-origin policy, which page
    // script cannot lift. A capture that must reach cross-origin frames has to
    // come from the CDP side (`CapturePage`), which is not bound by it.
    //
    // Unlike a CDP snapshot, the live DOM does hold the element's own children
    // — the fallback markup an `<object>` shows only when it fails to load,
    // and the text an `<iframe>` shows only in a browser without frames — so
    // when a document did load, that markup is *not rendered* and is skipped
    // rather than emitted alongside the document.
    val embedded = element.frameDocumentElement()
    if (embedded != null) {
        flowElement(embedded)
        return
    }
    element.childNodes.asList().forEach { node ->
        node.asTextOrNull?.let { +it.data } // escaping done on render
        node.asElementOrNull?.let { flowElement(it) }
    }
}

/**
 * The root element of the document this element embeds, or `null` when it
 * embeds none, when the frame is cross-origin, or when it has not yet
 * committed a document.
 *
 * Reading `contentDocument` on a cross-origin frame is not an error — the
 * browser simply hands back `null` (unlike `contentWindow.document`, which
 * throws a `SecurityError`) — so no origin comparison or guard is needed.
 */
private fun Element.frameDocumentElement(): Element? =
    // The typed DOM API, not `asDynamic()`: a `dynamic as? Element` cast is
    // always `null` in Kotlin/JS, because an external interface carries no
    // runtime type information for the check to succeed.
    // Same reason as the walk above: `is HTMLIFrameElement` would be false for a
    // frame *nested inside another frame*, so the element is recognised by name
    // and its `contentDocument` read dynamically.
    when (localName) {
        "iframe", "frame", "object" ->
            asDynamic().contentDocument?.documentElement.unsafeCast<Element?>()
        else -> null
    }

/**
 * The live state of this form control, read off its DOM properties.
 *
 * Read dynamically, never through `is HTMLInputElement` and friends — the same
 * realm problem as [asTextOrNull]: a control inside a frame fails that check.
 * The computed style comes from the element's own window for the same reason.
 */
private fun Element.formControlState(attributes: Map<String, String>): FormControlState {
    val control = asDynamic()
    return FormControlState(
        value = when (localName) {
            // every selected option, not the first a select's own `value` reports
            "select" -> when (val values = selectedOptionValues(control.selectedOptions)) {
                null -> stringOrNull(control.value)
                else -> selectValue(values)
            }
            else -> stringOrNull(control.value)
        },
        checked = booleanOrNull(control.checked),
        selected = booleanOrNull(control.selected),
        // a computed-style lookup, so only where the capture reads it
        masked = readsMaskedState(localName, attributes) && isMasked(),
        select = if (localName == "option") enclosingSelect()?.attributeMap() else null,
        text = when (localName) {
            "textarea" -> stringOrNull(control.defaultValue)
            "option" -> stringOrNull(control.text)
            else -> null
        },
    )
}

// Plain functions, not extensions: an extension called on a `dynamic`
// receiver compiles to a dynamic JS method call of the same name.

/** A JS property [value] as a [String], or `null` when it is none (absent on the element). */
private fun stringOrNull(value: dynamic): String? = if (jsTypeOf(value) == "string") value.unsafeCast<String>() else null

/**
 * The `value` of each option in a select's `selectedOptions` [collection], in
 * tree order, or `null` when the select has no such property.
 */
private fun selectedOptionValues(collection: dynamic): List<String>? {
    if (collection == null) return null
    val length = collection.length.unsafeCast<Int>()
    return (0 until length).mapNotNull { stringOrNull(collection.item(it).value) }
}

/** A JS property [value] as a [Boolean], or `null` when it is none (absent on the element). */
private fun booleanOrNull(value: dynamic): Boolean? = if (jsTypeOf(value) == "boolean") value.unsafeCast<Boolean>() else null

/** The `<select>` this `<option>` belongs to, through an `<optgroup>`, if any. */
private fun Element.enclosingSelect(): Element? =
    closest("select, datalist")?.takeIf { it.localName == "select" }

/** The element's attributes, minus the `data-markanywhere-*` ones only a producer may write. */
private fun Element.attributeMap(): Map<String, String> =
    attributes.asList().associate { it.name to it.value }.withoutCaptureAnnotations()

/**
 * Whether a user can scroll this element's content, which makes it focusable
 * in a browser — judged by the rule the CDP capture applies too
 * ([isUserScrollable]). The computed style is read only for an element whose
 * content overflows it at all.
 */
private fun Element.isUserScrollable(): Boolean {
    if (scrollWidth <= clientWidth && scrollHeight <= clientHeight) return false
    val style = ownerDocument?.defaultView?.getComputedStyle(this) ?: return false
    return isUserScrollable(
        element = localName,
        overflowX = style.getPropertyValue("overflow-x"),
        overflowY = style.getPropertyValue("overflow-y"),
        scrollWidth = scrollWidth,
        scrollHeight = scrollHeight,
        clientWidth = clientWidth,
        clientHeight = clientHeight,
    )
}

/**
 * Whether this element renders its text masked, judging its computed
 * `-webkit-text-security` as the CDP capture does ([isMaskingTextSecurity]).
 */
private fun Element.isMasked(): Boolean = isMaskingTextSecurity(
    ownerDocument?.defaultView
        ?.getComputedStyle(this)
        ?.getPropertyValue("-webkit-text-security")
)

/**
 * This node as a [Text], or `null` when it is not one.
 *
 * Dispatches on `nodeType`, never on `is Text`: an iframe's document is a
 * separate JS realm with its own DOM constructors, so `instanceof Text` —
 * which is what a Kotlin/JS `is` compiles to — is **false** for every node
 * inside a frame. Keying the walk off the type check silently emitted each
 * frame as an empty `<html></html>`. The `unsafeCast` is a compile-time
 * no-op, so this costs nothing at runtime.
 *
 * Read its [Text.data], not `wholeText`: the latter concatenates every
 * logically adjacent text node, so walking two adjacent siblings (the shape
 * a runtime renderer leaves behind) would emit their combined text twice.
 */
private val Node.asTextOrNull: Text?
    get() = if (nodeType == Node.TEXT_NODE) unsafeCast<Text>() else null

/**
 * This node as an [Element], or `null` when it is not one.
 *
 * Same realm-agnostic `nodeType` dispatch as [asTextOrNull].
 */
private val Node.asElementOrNull: Element?
    get() = if (nodeType == Node.ELEMENT_NODE) unsafeCast<Element>() else null
