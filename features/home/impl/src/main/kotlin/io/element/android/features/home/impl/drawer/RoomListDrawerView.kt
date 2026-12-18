/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.components.RoomSummaryPlaceholderRow
import io.element.android.features.home.impl.components.RoomSummaryRow
import io.element.android.features.home.impl.contentType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.OnVisibleRangeChangeEffect
import io.element.android.libraries.matrix.api.core.RoomId

@Composable
internal fun RoomListDrawerView(
    state: RoomListDrawerState,
    onRoomClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (val contentState = state.contentState) {
        is RoomListDrawerContentState.Loading -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                repeat(contentState.count) { index ->
                    item {
                        RoomSummaryPlaceholderRow()
                        if (index != contentState.count - 1) {
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
        RoomListDrawerContentState.Empty -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.screen_roomlist_empty_title),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        is RoomListDrawerContentState.Rooms -> {
            val lazyListState = rememberLazyListState()
            OnVisibleRangeChangeEffect(
                lazyListState = lazyListState,
                onChange = state.onVisibleRangeChanged,
            )
            LazyColumn(
                state = lazyListState,
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(
                    items = contentState.summaries,
                    contentType = { _, room -> room.contentType() },
                ) { index, room ->
                    val isSelected = room.roomId == state.currentRoomId
                    RoomSummaryRow(
                        room = room,
                        hideInviteAvatars = false,
                        isInviteSeen = true,
                        showUnreadCount = state.showUnreadCount,
                        showAllActivity = state.showAllActivity,
                        enableLongClick = false,
                        onClick = { onRoomClick(it.roomId) },
                        eventSink = {},
                        modifier = Modifier
                            .background(if (isSelected) ElementTheme.colors.bgSubtleSecondary else Color.Transparent)
                            .semantics { selected = isSelected },
                    )
                    if (index != contentState.summaries.lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomListDrawerViewPreview(
    @PreviewParameter(RoomListDrawerStatePreviewParam::class) state: RoomListDrawerState,
) = ElementPreview {
    RoomListDrawerView(
        state = state,
        onRoomClick = {},
    )
}
