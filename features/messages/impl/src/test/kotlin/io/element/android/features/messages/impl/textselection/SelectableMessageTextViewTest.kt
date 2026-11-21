/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.textselection

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.Selection
import android.text.SpannableString
import android.text.Spanned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.textcomposer.ElementRichTextEditorStyle
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import io.element.android.wysiwyg.view.BulletListStyleConfig
import io.element.android.wysiwyg.view.CodeBlockStyleConfig
import io.element.android.wysiwyg.view.InlineCodeStyleConfig
import io.element.android.wysiwyg.view.PillStyleConfig
import io.element.android.wysiwyg.view.StyleConfig
import org.junit.Test

class SelectableMessageTextViewTest : RobolectricTest() {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun aTestStyleConfig(): StyleConfig {
        val t = ColorDrawable(0)
        return StyleConfig(
            BulletListStyleConfig(0f, 0f),
            InlineCodeStyleConfig(0, 0, 1f, t, t, t, t),
            CodeBlockStyleConfig(0, 0, 1f, t),
            PillStyleConfig(0),
        )
    }

    @Test
    fun `production overlay scroll view factory creates selectable text view without lateinit crash`() = runAndroidComposeUiTest {
        var createdView: SelectableMessageTextView? = null
        setSafeContent {
            ElementPreview {
                val styleConfig = ElementRichTextEditorStyle.textStyle().toPublicStyleConfig(LocalDensity.current)
                val scrollView = createSelectableMessageScrollView(context, styleConfig)
                createdView = (scrollView.getChildAt(0) as SelectableMessageTextView).apply {
                    setSelectableContent("Alpha bravo charlie delta echo foxtrot")
                }
            }
        }
        val view = requireNotNull(createdView)
        assertThat(view.isTextSelectable).isTrue()
        assertThat(view.text.toString()).isEqualTo("Alpha bravo charlie delta echo foxtrot")
    }

    @Test
    fun `is selectable and clears link click listeners`() {
        val view = SelectableMessageTextView(context, aTestStyleConfig())
        assertThat(view.isTextSelectable).isTrue()
        assertThat(view.isFocusable).isTrue()
        assertThat(view.isFocusableInTouchMode).isTrue()
        assertThat(view.onLinkClickedListener).isNull()
        assertThat(view.onLinkLongClickedListener).isNull()
    }

    @Test
    fun `setSelectableContent skips setText on same reference and preserves selection`() {
        val view = SelectableMessageTextView(context, aTestStyleConfig())
        val source = SpannableString("Alpha bravo charlie")
        view.setSelectableContent(source)

        val spannable = view.text as android.text.Spannable
        Selection.setSelection(spannable, 6, 11)
        assertThat(view.selectionStart).isEqualTo(6)
        assertThat(view.selectionEnd).isEqualTo(11)

        // Same reference should not reset text or wipe selection
        view.setSelectableContent(source)
        assertThat(view.selectionStart).isEqualTo(6)
        assertThat(view.selectionEnd).isEqualTo(11)
        // Underlying source spannable must not be mutated with Selection spans
        assertThat(Selection.getSelectionStart(source)).isEqualTo(-1)
        assertThat(Selection.getSelectionEnd(source)).isEqualTo(-1)
    }

    @Test
    fun `setSelectableContent updates text when source reference changes`() {
        val view = SelectableMessageTextView(context, aTestStyleConfig())
        view.setSelectableContent("Initial message")
        assertThat(view.text.toString()).isEqualTo("Initial message")

        view.setSelectableContent("Edited message")
        assertThat(view.text.toString()).isEqualTo("Edited message")
    }

    @Test
    fun `copy context menu action extracts only selected substring and collapses selection`() {
        val copied = mutableListOf<String>()
        val view = SelectableMessageTextView(context, aTestStyleConfig()).apply {
            onCopySelection = { copied.add(it) }
        }
        view.setSelectableContent(SpannableString("Alpha bravo charlie").apply {
            setSpan(Any(), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        })
        Selection.setSelection(view.text as android.text.Spannable, 6, 11)

        val handled = view.onTextContextMenuItem(android.R.id.copy)

        assertThat(handled).isTrue()
        assertThat(copied).containsExactly("bravo")
        assertThat(view.hasSelection()).isFalse()
    }
}
