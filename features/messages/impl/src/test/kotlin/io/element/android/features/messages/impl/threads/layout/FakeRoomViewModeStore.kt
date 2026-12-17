/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.layout

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeRoomViewModeStore : RoomViewModeStore {
    private val modes = MutableStateFlow(emptyMap<RoomId, RoomViewMode>())

    override fun modeFlow(roomId: RoomId): Flow<RoomViewMode> = modes.map { it[roomId] ?: RoomViewMode.Threads }

    override suspend fun setMode(roomId: RoomId, mode: RoomViewMode) {
        modes.value += roomId to mode
    }
}
