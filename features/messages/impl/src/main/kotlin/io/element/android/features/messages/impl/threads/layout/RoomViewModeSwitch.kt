/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.layout

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.SegmentedButton
import io.element.android.libraries.ui.strings.CommonStrings

/** The Threads | Timeline switch shown below a room's top bar. */
@Composable
fun RoomViewModeSwitch(
    mode: RoomViewMode,
    onModeChange: (RoomViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        RoomViewMode.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                index = index,
                count = RoomViewMode.entries.size,
                selected = entry == mode,
                onClick = { if (entry != mode) onModeChange(entry) },
                text = when (entry) {
                    RoomViewMode.Threads -> stringResource(CommonStrings.common_threads)
                    RoomViewMode.Timeline -> stringResource(R.string.screen_room_mode_timeline)
                },
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomViewModeSwitchPreview() = ElementPreview {
    RoomViewModeSwitch(mode = RoomViewMode.Threads, onModeChange = {})
}
