/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl.drawer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.BlockAppDrawerGestures
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test
import org.robolectric.annotation.Config

@Config(qualifiers = "w450dp-h800dp")
class RoomListDrawerLayoutTest : RobolectricTest() {
    @Test
    fun `drawer body mounts only when opened and unmounts after closing`() = runAndroidComposeUiTest {
        val fixture = Fixture()
        setDrawer(fixture)
        runOnIdle { assertThat(fixture.bodyMounts).isEqualTo(0) }
        runOnIdle { fixture.open.value = true }
        onNodeWithText("Chats").assertIsDisplayed()
        onNodeWithText("Room list").assertIsDisplayed()
        runOnIdle { assertThat(fixture.bodyMounts).isEqualTo(1) }
        onNodeWithContentDescription("Close").performClick()
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        runOnIdle {
            assertThat(fixture.closeCalls).isAtLeast(1)
            assertThat(fixture.bodyDisposals).isEqualTo(1)
        }
    }

    @Test
    fun `swipe left to right opens drawer when enabled and is ignored when disabled`() = runAndroidComposeUiTest {
        val fixture = Fixture(initiallyEnabled = false)
        setDrawer(fixture)
        onNodeWithTag("page").performTouchInput { swipeRight(startX = 20f, endX = 350f) }
        waitForIdle()
        runOnIdle { assertThat(fixture.openCalls).isEqualTo(0) }

        runOnIdle { fixture.enabled.value = true }
        waitForIdle()
        onNodeWithTag("page").performTouchInput { swipeRight(startX = 20f, endX = 350f) }
        waitForIdle()
        runOnIdle { assertThat(fixture.openCalls).isEqualTo(1) }
        onNodeWithText("Chats").assertIsDisplayed()
    }

    @Test
    fun `BlockAppDrawerGestures prevents swipe to open`() = runAndroidComposeUiTest {
        val fixture = Fixture()
        setDrawer(fixture) { BlockAppDrawerGestures() }
        onNodeWithTag("page").performTouchInput { swipeRight(startX = 20f, endX = 350f) }
        waitForIdle()
        runOnIdle { assertThat(fixture.openCalls).isEqualTo(0) }
    }

    @Test
    fun `disabling drawer while open closes it`() = runAndroidComposeUiTest {
        val fixture = Fixture(initiallyOpen = true)
        setDrawer(fixture)
        onNodeWithText("Chats").assertIsDisplayed()
        runOnIdle { fixture.enabled.value = false }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        onNodeWithText("Chats").assertIsNotDisplayed()
        runOnIdle {
            assertThat(fixture.closeCalls).isAtLeast(1)
            assertThat(fixture.bodyDisposals).isEqualTo(1)
        }
    }

    private class Fixture(
        initiallyEnabled: Boolean = true,
        initiallyOpen: Boolean = false,
    ) {
        val enabled = mutableStateOf(initiallyEnabled)
        val open = mutableStateOf(initiallyOpen)
        var openCalls = 0
        var closeCalls = 0
        var bodyMounts = 0
        var bodyDisposals = 0
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setDrawer(
        fixture: Fixture,
        pageContent: @Composable () -> Unit = {},
    ) {
        setSafeContent {
            ElementTheme {
                RoomListDrawerLayout(
                    isEnabled = fixture.enabled.value,
                    isOpen = fixture.open.value,
                    onOpen = {
                        fixture.openCalls++
                        fixture.open.value = true
                    },
                    onClose = {
                        fixture.closeCalls++
                        fixture.open.value = false
                    },
                    drawerBody = { modifier ->
                        DisposableEffect(Unit) {
                            fixture.bodyMounts++
                            onDispose { fixture.bodyDisposals++ }
                        }
                        Box(modifier.testTag("drawer_body")) { Text("Room list") }
                    },
                    modifier = Modifier.width(420.dp).height(640.dp),
                ) {
                    Box(Modifier.fillMaxSize().testTag("page")) {
                        pageContent()
                    }
                }
            }
        }
        waitForIdle()
    }
}
