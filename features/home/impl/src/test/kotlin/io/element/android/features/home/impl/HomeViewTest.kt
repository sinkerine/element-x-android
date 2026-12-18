/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class HomeViewTest : RobolectricTest() {
    @Test
    fun `Home toolbar has Chats and Spaces without a Threads button`() = runAndroidComposeUiTest<ComponentActivity> {
        setContent { Home(aHomeState()) }
        onAllNodesWithContentDescription("Threads").assertCountEquals(0)
        onNodeWithContentDescription("Chats").assertIsDisplayed()
        onNodeWithContentDescription("Spaces").assertIsDisplayed()
    }

    @Composable
    private fun Home(state: HomeState) = ElementPreview {
        HomeView(
            homeState = state,
            onRoomClick = { _, _ -> },
            onSettingsClick = {},
            onAddAccountClick = {},
            onSwitchToAccount = {},
            onSetUpRecoveryClick = {},
            onConfirmRecoveryKeyClick = {},
            onStartChatClick = {},
            onCreateSpaceClick = {},
            onRoomSettingsClick = {},
            onMenuActionClick = {},
            onReportRoomClick = {},
            onDeclineInviteAndBlockUser = {},
            acceptDeclineInviteView = {},
            leaveRoomView = {},
        )
    }
}
