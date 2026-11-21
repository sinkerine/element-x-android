/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.textselection

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.utils.AppDrawerGestureBlocker
import io.element.android.libraries.designsystem.utils.LocalAppDrawerGestureBlocker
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

    @Test
    fun `overlay blocks app drawer gestures while open and unblocks on dismiss`() = runAndroidComposeUiTest {
        val blocker = AppDrawerGestureBlocker()
        var open by mutableStateOf(true)
        val target = MessageTextSelectionTarget(
            eventId = EventId("\$event1"),
            uniqueId = UniqueId("unique1"),
            content = SelectableContent.TextMessage("Alpha bravo charlie", "Alpha bravo charlie"),
        )

        setSafeContent {
            CompositionLocalProvider(LocalAppDrawerGestureBlocker provides blocker) {
                if (open) {
                    MessageTextSelectionOverlay(
                        target = target,
                        snackbarHostState = SnackbarHostState(),
                        onCopyText = {},
                        onDismiss = { open = false },
                    )
                }
            }
        }

        assertThat(blocker.isBlocked).isTrue()
        open = false
        waitForIdle()
        assertThat(blocker.isBlocked).isFalse()
    }
}
