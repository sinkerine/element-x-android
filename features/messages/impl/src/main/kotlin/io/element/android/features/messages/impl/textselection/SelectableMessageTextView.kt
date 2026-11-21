/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.textselection

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Selection
import android.text.Spannable
import android.text.SpannableStringBuilder
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import io.element.android.wysiwyg.EditorStyledTextView
import io.element.android.wysiwyg.compose.CodeBackgroundStyle
import io.element.android.wysiwyg.compose.RichTextEditorStyle
import io.element.android.wysiwyg.display.MentionDisplayHandler
import io.element.android.wysiwyg.display.TextDisplay
import io.element.android.wysiwyg.view.BulletListStyleConfig
import io.element.android.wysiwyg.view.CodeBlockStyleConfig
import io.element.android.wysiwyg.view.InlineCodeStyleConfig
import io.element.android.wysiwyg.view.PillStyleConfig
import io.element.android.wysiwyg.view.StyleConfig
import kotlin.math.roundToInt

internal val DEFAULT_MENTION_DISPLAY_HANDLER = object : MentionDisplayHandler {
    override fun resolveAtRoomMentionDisplay(): TextDisplay = TextDisplay.Plain
    override fun resolveMentionDisplay(text: String, url: String): TextDisplay = TextDisplay.Plain
}

@SuppressLint("ViewConstructor")
internal class SelectableMessageTextView(context: Context, initialStyle: StyleConfig) : EditorStyledTextView(context, null, 0) {
    private var lastAppliedSource: CharSequence? = null
    var onCopySelection: ((String) -> Unit)? = null

    init {
        isNativeCodeEnabled = false
        updateStyle(initialStyle, DEFAULT_MENTION_DISPLAY_HANDLER)
        setTextIsSelectable(true)
        isFocusable = true
        isFocusableInTouchMode = true
        onLinkClickedListener = null
        onLinkLongClickedListener = null
    }

    fun setSelectableContent(content: CharSequence) {
        if (lastAppliedSource === content) return
        lastAppliedSource = content
        setText(SpannableStringBuilder(content), BufferType.SPANNABLE)
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id != android.R.id.copy) return super.onTextContextMenuItem(id)
        val currentText = text ?: return true
        val start = minOf(selectionStart, selectionEnd)
        val end = maxOf(selectionStart, selectionEnd)
        if (start >= 0 && end > start) {
            onCopySelection?.invoke(extractSelectablePlainText(currentText, start, end))
            (currentText as? Spannable)?.let { Selection.setSelection(it, end) }
        }
        return true
    }
}

internal fun RichTextEditorStyle.toPublicStyleConfig(density: Density): StyleConfig = with(density) {
    val ic = inlineCode
    val b = ic.background
    val cb = codeBlock
    val icStyle = InlineCodeStyleConfig(
        horizontalPadding = ic.horizontalPadding.roundToPx(),
        verticalPadding = ic.verticalPadding.roundToPx(),
        relativeTextSize = ic.relativeTextSize,
        singleLineBg = b.singleLine.toBg(),
        multiLineBgLeft = b.multiLineLeft.toBg(),
        multiLineBgMid = b.multiLineMiddle.toBg(),
        multiLineBgRight = b.multiLineRight.toBg(),
    )
    val cbStyle = CodeBlockStyleConfig(cb.leadingMargin.roundToPx(), cb.verticalPadding.roundToPx(), cb.relativeTextSize, cb.background.toBg())
    return StyleConfig(
        bulletList = BulletListStyleConfig(bulletGapWidth = bulletList.bulletGapWidth.toPx(), bulletRadius = bulletList.bulletRadius.toPx()),
        inlineCode = icStyle,
        codeBlock = cbStyle,
        pill = PillStyleConfig(backgroundColor = pill.backgroundColor.toArgb()),
    )
}

private fun CodeBackgroundStyle.toBg(): GradientDrawable = with(density) {
    val tl = cornerRadiusTopLeft.toPx()
    val tr = cornerRadiusTopRight.toPx()
    val br = cornerRadiusBottomRight.toPx()
    val bl = cornerRadiusBottomLeft.toPx()
    val fill = color.toArgb()
    val strokeColor = borderColor.toArgb()
    val strokePx = borderWidth.toPx().roundToInt()
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(fill)
    g.setStroke(strokePx, strokeColor)
    g.cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
    g
}
