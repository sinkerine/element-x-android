/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.home.impl.roomlist.generateRoomListRoomSummaryList
import io.element.android.libraries.matrix.api.core.RoomId

internal class RoomListDrawerStatePreviewParam : PreviewParameterProvider<RoomListDrawerState> {
    override val values: Sequence<RoomListDrawerState>
        get() {
            val summaries = generateRoomListRoomSummaryList()
            return sequenceOf(
                aRoomListDrawerState(
                    contentState = RoomListDrawerContentState.Rooms(summaries),
                    currentRoomId = summaries.firstOrNull()?.roomId,
                ),
                aRoomListDrawerState(
                    contentState = RoomListDrawerContentState.Loading(),
                ),
                aRoomListDrawerState(
                    contentState = RoomListDrawerContentState.Empty,
                ),
            )
        }
}

internal fun aRoomListDrawerState(
    contentState: RoomListDrawerContentState = RoomListDrawerContentState.Empty,
    currentRoomId: RoomId? = null,
    showUnreadCount: Boolean = true,
    showAllActivity: Boolean = false,
    onVisibleRangeChanged: (IntRange) -> Unit = {},
) = RoomListDrawerState(
    contentState = contentState,
    currentRoomId = currentRoomId,
    showUnreadCount = showUnreadCount,
    showAllActivity = showAllActivity,
    onVisibleRangeChanged = onVisibleRangeChanged,
)
