/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.textselection

import android.text.Spanned
import io.element.android.libraries.maths.api.MathsSpan
import io.element.android.libraries.textcomposer.mentions.MentionSpan
import io.element.android.wysiwyg.view.spans.CustomMentionSpan
import io.element.android.wysiwyg.view.spans.ExtraCharacterSpan

private data class SpanReplacement(val start: Int, val end: Int, val text: CharSequence)

internal fun extractSelectablePlainText(source: CharSequence, start: Int, end: Int): String {
    val safeStart = minOf(start, end).coerceIn(0, source.length)
    val safeEnd = maxOf(start, end).coerceIn(0, source.length)
    if (safeStart >= safeEnd) return ""
    if (source !is Spanned) return source.subSequence(safeStart, safeEnd).toString()
    val replacements = mutableListOf<SpanReplacement>()
    fun addFull(span: Any, text: CharSequence) {
        if (text.isEmpty()) return
        val s = source.getSpanStart(span)
        val e = source.getSpanEnd(span)
        if (s in safeStart..<e && e <= safeEnd) replacements.add(SpanReplacement(s, e, text))
    }
    source.getSpans(safeStart, safeEnd, MathsSpan::class.java).forEach { addFull(it, it.tex) }
    source.getSpans(safeStart, safeEnd, ExtraCharacterSpan::class.java).forEach { span ->
        val s = source.getSpanStart(span).coerceAtLeast(safeStart)
        val e = source.getSpanEnd(span).coerceAtMost(safeEnd)
        if (s < e) replacements.add(SpanReplacement(s, e, ""))
    }
    source.getSpans(safeStart, safeEnd, CustomMentionSpan::class.java).forEach { addFull(it, (it.providedSpan as? MentionSpan)?.displayText ?: "") }
    source.getSpans(safeStart, safeEnd, MentionSpan::class.java).forEach { addFull(it, it.displayText) }
    if (replacements.isEmpty()) return source.subSequence(safeStart, safeEnd).toString()
    replacements.sortWith(compareBy<SpanReplacement> { it.start }.thenByDescending { it.end })
    val result = StringBuilder(safeEnd - safeStart)
    var cursor = safeStart
    for (r in replacements) {
        if (r.start < cursor) continue
        if (r.start > cursor) result.append(source, cursor, r.start)
        result.append(r.text)
        cursor = r.end
    }
    if (cursor < safeEnd) result.append(source, cursor, safeEnd)
    return result.toString()
}
