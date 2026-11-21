/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.textselection

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.testtags.TestTags
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

class MessageTextSelectionOverlayTest : RobolectricTest() {
    @Test
    fun `overlay displays text and wires close and copy all actions`() = runAndroidComposeUiTest {
        var dismissed = false
        val copied = mutableListOf<String>()
        val target = MessageTextSelectionTarget(
            eventId = EventId("\$event1"),
            uniqueId = UniqueId("unique1"),
            content = SelectableContent.TextMessage(
                formattedText = "Alpha bravo charlie",
                plainText = "Alpha bravo charlie",
            ),
        )

        setSafeContent {
            MessageTextSelectionOverlay(
                target = target,
                snackbarHostState = SnackbarHostState(),
                onCopyText = { copied.add(it) },
                onDismiss = { dismissed = true },
            )
        }

        onNodeWithTag(TestTags.messageTextSelectionOverlay.value).assertIsDisplayed()
        onNodeWithText("Alpha bravo charlie").assertIsDisplayed()

        onNodeWithTag(TestTags.messageTextSelectionCopyAll.value)
            .assertContentDescriptionEquals("Copy")
            .performClick()
        assertThat(copied).containsExactly("Alpha bravo charlie")

        onNodeWithTag(TestTags.messageTextSelectionClose.value)
            .assertContentDescriptionEquals("Close")
            .performClick()
        assertThat(dismissed).isTrue()
    }
}
