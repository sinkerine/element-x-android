/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.StateFlow

/** Session-scoped chat room list drawer shown over the logged-in flow on left-to-right swipe. */
interface RoomListDrawer {
    val isOpen: StateFlow<Boolean>

    /** Shows the drawer. No-op when unavailable or already open. */
    fun open()

    /** Hides the drawer. */
    fun close()

    /**
     * Wraps [content] in the modal drawer displaying the chat room list.
     *
     * @param isAvailable gates whether the drawer can be opened (e.g. FTUE complete and not on Home).
     * @param currentRoomId the currently open room, if any, used to highlight the active row.
     * @param onRoomClick called when the user selects a room from the drawer.
     */
    @Composable
    fun Layout(
        isAvailable: Boolean,
        currentRoomId: RoomId?,
        onRoomClick: (RoomId) -> Unit,
        modifier: Modifier,
        content: @Composable () -> Unit,
    )
}
