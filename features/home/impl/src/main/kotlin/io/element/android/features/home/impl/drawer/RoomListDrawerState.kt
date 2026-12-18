/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import androidx.compose.runtime.Immutable
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class RoomListDrawerState(
    val contentState: RoomListDrawerContentState,
    val currentRoomId: RoomId?,
    val showUnreadCount: Boolean,
    val showAllActivity: Boolean,
    val onVisibleRangeChanged: (IntRange) -> Unit,
)

@Immutable
internal sealed interface RoomListDrawerContentState {
    data class Loading(val count: Int = 8) : RoomListDrawerContentState
    data object Empty : RoomListDrawerContentState
    data class Rooms(val summaries: ImmutableList<RoomListRoomSummary>) : RoomListDrawerContentState
}
