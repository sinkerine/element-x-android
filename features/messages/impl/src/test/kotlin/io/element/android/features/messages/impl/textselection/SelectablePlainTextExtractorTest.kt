/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.textselection

import android.graphics.Canvas
import android.text.SpannableStringBuilder
import android.text.Spanned
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.utils.FakeMentionSpanFormatter
import io.element.android.libraries.maths.api.MathsLayout
import io.element.android.libraries.maths.api.MathsSpan
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.textcomposer.mentions.MentionSpan
import io.element.android.libraries.textcomposer.mentions.MentionType
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.view.spans.CustomMentionSpan
import io.element.android.wysiwyg.view.spans.ExtraCharacterSpan
import org.junit.Test

class SelectablePlainTextExtractorTest : RobolectricTest() {
    private val dummyMathsLayout = object : MathsLayout {
        override val widthEm: Float = 1f
        override val heightEm: Float = 1f
        override val depthEm: Float = 0f
        override fun draw(canvas: Canvas, fontSizePx: Float, color: Int) = Unit
    }

    @Test
    fun `extracts partial slice from plain text`() {
        val result = extractSelectablePlainText("Alpha bravo charlie delta", 6, 19)
        assertThat(result).isEqualTo("bravo charlie")
    }

    @Test
    fun `clamps out of bounds and reversed selection ranges`() {
        val text = "Hello world"
        assertThat(extractSelectablePlainText(text, -5, 50)).isEqualTo("Hello world")
        assertThat(extractSelectablePlainText(text, 11, 6)).isEqualTo("world")
        assertThat(extractSelectablePlainText(text, 4, 4)).isEqualTo("")
    }

    @Test
    fun `preserves multiline code indentation and surrogate pairs`() {
        val text = "fun test() {\n    val x = \"🎉🚀\"\n}"
        val sliceStart = text.indexOf("val x")
        val sliceEnd = text.indexOf("\n}")
        assertThat(extractSelectablePlainText(text, 0, text.length)).isEqualTo(text)
        assertThat(extractSelectablePlainText(text, sliceStart, sliceEnd)).isEqualTo("val x = \"🎉🚀\"")
    }

    @Test
    fun `preserves RTL and bidi text verbatim`() {
        val text = "שלום Alice مرحبا"
        assertThat(extractSelectablePlainText(text, 0, text.length)).isEqualTo(text)
        assertThat(extractSelectablePlainText(text, 5, 10)).isEqualTo("Alice")
    }

    @Test
    fun `replaces MathsSpan object replacement character with tex`() {
        val builder = SpannableStringBuilder("Formula ")
        val start = builder.length
        builder.append('\uFFFC')
        builder.setSpan(
            MathsSpan(tex = "E = mc^2", layout = dummyMathsLayout, displayMode = false),
            start,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        builder.append(" done")

        assertThat(extractSelectablePlainText(builder, 0, builder.length))
            .isEqualTo("Formula E = mc^2 done")
        assertThat(extractSelectablePlainText(builder, start, start + 1))
            .isEqualTo("E = mc^2")
    }

    @Test
    fun `strips ExtraCharacterSpan placeholder characters`() {
        val builder = SpannableStringBuilder("Line 1\n")
        val extraStart = builder.length
        builder.append('\u200B')
        builder.setSpan(ExtraCharacterSpan(), extraStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.append("Line 2")

        assertThat(extractSelectablePlainText(builder, 0, builder.length))
            .isEqualTo("Line 1\nLine 2")
    }

    @Test
    fun `resolves MentionSpan and CustomMentionSpan displayText when fully covered`() {
        val mentionSpan = MentionSpan(MentionType.User(UserId("@alice:matrix.org")))
        mentionSpan.updateDisplayText(FakeMentionSpanFormatter { "@Alice" })

        val builder = SpannableStringBuilder("Hi ")
        val mentionStart = builder.length
        builder.append("@alice:matrix.org")
        val mentionEnd = builder.length
        builder.setSpan(
            CustomMentionSpan(mentionSpan, "https://matrix.to/#/@alice:matrix.org"),
            mentionStart,
            mentionEnd,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        builder.append("!")

        assertThat(extractSelectablePlainText(builder, 0, builder.length))
            .isEqualTo("Hi @Alice!")
    }

    @Test
    fun `partial slice cutting through a mention falls back to underlying characters`() {
        val mentionSpan = MentionSpan(MentionType.User(UserId("@alice:matrix.org")))
        mentionSpan.updateDisplayText(FakeMentionSpanFormatter { "@Alice" })

        val builder = SpannableStringBuilder("Hi ")
        val mentionStart = builder.length
        builder.append("@alice:matrix.org")
        builder.setSpan(
            CustomMentionSpan(mentionSpan, "https://matrix.to/#/@alice:matrix.org"),
            mentionStart,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )

        assertThat(extractSelectablePlainText(builder, mentionStart + 1, mentionStart + 6))
            .isEqualTo("alice")
    }

    @Test
    fun `resolves standalone MentionSpan displayText when fully covered`() {
        val mentionSpan = MentionSpan(MentionType.Everyone)
        mentionSpan.updateDisplayText(FakeMentionSpanFormatter { "@room" })

        val builder = SpannableStringBuilder("Ping ")
        val start = builder.length
        builder.append("@all")
        builder.setSpan(mentionSpan, start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        assertThat(extractSelectablePlainText(builder, 0, builder.length))
            .isEqualTo("Ping @room")
    }
}
