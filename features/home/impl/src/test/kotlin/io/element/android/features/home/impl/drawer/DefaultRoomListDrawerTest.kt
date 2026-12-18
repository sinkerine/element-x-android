/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.datasource.RoomListRoomSummaryFactory
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultRoomListDrawerTest {
    @Test
    fun `open and close toggle drawer state`() = runTest {
        val drawer = createDrawer()
        assertThat(drawer.isOpen.value).isFalse()

        drawer.open()
        assertThat(drawer.isOpen.value).isTrue()

        drawer.close()
        assertThat(drawer.isOpen.value).isFalse()
    }

    @Test
    fun `unavailable drawer ignores open and closes if already open`() = runTest {
        val drawer = createDrawer()
        drawer.setAvailable(false)

        drawer.open()
        assertThat(drawer.isOpen.value).isFalse()

        drawer.setAvailable(true)
        drawer.open()
        assertThat(drawer.isOpen.value).isTrue()

        drawer.setAvailable(false)
        assertThat(drawer.isOpen.value).isFalse()
    }

    private fun TestScope.createDrawer(): DefaultRoomListDrawer = DefaultRoomListDrawer(
        presenter = RoomListDrawerPresenter(
            roomListService = FakeRoomListService(),
            roomListRoomSummaryFactory = RoomListRoomSummaryFactory(
                dateFormatter = FakeDateFormatter(),
                roomLatestEventFormatter = FakeRoomLatestEventFormatter(),
            ),
            coroutineDispatchers = testCoroutineDispatchers(),
            featureFlagService = FakeFeatureFlagService(),
        ),
    )
}
