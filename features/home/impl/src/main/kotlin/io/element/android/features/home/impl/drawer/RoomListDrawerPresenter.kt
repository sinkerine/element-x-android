/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import dev.zacsweers.metro.Inject
import io.element.android.features.home.impl.datasource.RoomListRoomSummaryFactory
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.api.ShowAllActivityInRoomListFeature
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class RoomListDrawerPresenter(
    private val roomListService: RoomListService,
    private val roomListRoomSummaryFactory: RoomListRoomSummaryFactory,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val featureFlagService: FeatureFlagService,
) {
    @Composable
    internal fun present(currentRoomId: RoomId?): RoomListDrawerState {
        val coroutineScope = rememberCoroutineScope()
        val loadingState by roomListService.allRooms.loadingState.collectAsState()
        val summaries by produceState<ImmutableList<RoomListRoomSummary>>(initialValue = persistentListOf(), roomListService) {
            roomListService.allRooms.summaries.collect { roomSummaries ->
                value = withContext(coroutineDispatchers.computation) {
                    roomSummaries
                        .asSequence()
                        .filter { !it.info.isSpace && it.info.currentUserMembership == CurrentUserMembership.JOINED }
                        .map { roomListRoomSummaryFactory.create(it) }
                        .distinctBy { it.roomId }
                        .toImmutableList()
                }
            }
        }
        val showUnreadCount by produceState(initialValue = false, featureFlagService) {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.UnreadIndicatorCount).collect { value = it }
        }
        val showAllActivity by produceState(initialValue = false, featureFlagService) {
            featureFlagService.isFeatureEnabledFlow(ShowAllActivityInRoomListFeature).collect { value = it }
        }

        val contentState = when {
            summaries.isNotEmpty() -> RoomListDrawerContentState.Rooms(summaries)
            loadingState is RoomList.LoadingState.NotLoaded -> RoomListDrawerContentState.Loading()
            else -> RoomListDrawerContentState.Empty
        }

        return RoomListDrawerState(
            contentState = contentState,
            currentRoomId = currentRoomId,
            showUnreadCount = showUnreadCount,
            showAllActivity = showAllActivity,
            onVisibleRangeChanged = { range ->
                val visibleRoomIds = range.mapNotNull { index -> summaries.getOrNull(index)?.roomId }
                if (visibleRoomIds.isNotEmpty()) {
                    coroutineScope.launch {
                        roomListService.subscribeToVisibleRooms(visibleRoomIds)
                    }
                }
            },
        )
    }
}
