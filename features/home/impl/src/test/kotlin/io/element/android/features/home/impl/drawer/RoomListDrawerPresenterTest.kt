/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.datasource.RoomListRoomSummaryFactory
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RoomListDrawerPresenterTest {
    @Test
    fun `filters out spaces and non-joined rooms and exposes current room id`() = runTest {
        val joinedRoom = aRoomSummary(
            roomId = A_ROOM_ID,
            name = "General",
            isSpace = false,
            currentUserMembership = CurrentUserMembership.JOINED,
        )
        val spaceRoom = aRoomSummary(
            roomId = A_ROOM_ID_2,
            name = "My Space",
            isSpace = true,
            currentUserMembership = CurrentUserMembership.JOINED,
        )
        val invitedRoom = aRoomSummary(
            roomId = RoomId("!invited:domain"),
            name = "Invite",
            isSpace = false,
            currentUserMembership = CurrentUserMembership.INVITED,
        )
        val allRooms = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(joinedRoom, spaceRoom, invitedRoom)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(3)),
        )
        val presenter = RoomListDrawerPresenter(
            roomListService = FakeRoomListService(createRoomListLambda = { allRooms }),
            roomListRoomSummaryFactory = RoomListRoomSummaryFactory(
                dateFormatter = FakeDateFormatter(),
                roomLatestEventFormatter = FakeRoomLatestEventFormatter(),
            ),
            coroutineDispatchers = testCoroutineDispatchers(),
            featureFlagService = FakeFeatureFlagService(),
        )

        moleculeFlow(RecompositionMode.Immediate) {
            presenter.present(currentRoomId = A_ROOM_ID)
        }.test {
            var state = awaitItem()
            while (state.contentState !is RoomListDrawerContentState.Rooms) {
                state = awaitItem()
            }
            val rooms = (state.contentState as RoomListDrawerContentState.Rooms).summaries
            assertThat(rooms.map { it.roomId }).containsExactly(A_ROOM_ID)
            assertThat(state.currentRoomId).isEqualTo(A_ROOM_ID)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `emits Loading while NotLoaded and Empty when Loaded with no chats`() = runTest {
        val loadingState = MutableStateFlow<RoomList.LoadingState>(RoomList.LoadingState.NotLoaded)
        val allRooms = FakeDynamicRoomList(
            summaries = MutableStateFlow(emptyList()),
            loadingState = loadingState,
        )
        val presenter = RoomListDrawerPresenter(
            roomListService = FakeRoomListService(createRoomListLambda = { allRooms }),
            roomListRoomSummaryFactory = RoomListRoomSummaryFactory(
                dateFormatter = FakeDateFormatter(),
                roomLatestEventFormatter = FakeRoomLatestEventFormatter(),
            ),
            coroutineDispatchers = testCoroutineDispatchers(),
            featureFlagService = FakeFeatureFlagService(),
        )

        moleculeFlow(RecompositionMode.Immediate) {
            presenter.present(currentRoomId = null)
        }.test {
            assertThat(awaitItem().contentState).isInstanceOf(RoomListDrawerContentState.Loading::class.java)
            loadingState.value = RoomList.LoadingState.Loaded(0)
            var state = awaitItem()
            while (state.contentState !is RoomListDrawerContentState.Empty) {
                state = awaitItem()
            }
            assertThat(state.contentState).isEqualTo(RoomListDrawerContentState.Empty)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
