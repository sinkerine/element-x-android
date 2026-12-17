/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.layout

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How a joined room presents its messages. */
enum class RoomViewMode {
    /** The room's threads, newest activity first, with a composer that starts a new thread. */
    Threads,

    /** The room's main timeline. */
    Timeline,
}

/** Remembers each room's [RoomViewMode] on this device only. Rooms without a saved choice use [RoomViewMode.Threads]. */
interface RoomViewModeStore {
    fun modeFlow(roomId: RoomId): Flow<RoomViewMode>
    suspend fun setMode(roomId: RoomId, mode: RoomViewMode)
}

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DataStoreRoomViewModeStore(
    client: MatrixClient,
    factory: PreferenceDataStoreFactory,
) : RoomViewModeStore {
    private val dataStore = factory.create("elementx_room_view_mode_${client.sessionId.value.hash().take(16)}")

    override fun modeFlow(roomId: RoomId): Flow<RoomViewMode> {
        val key = stringPreferencesKey(roomId.value)
        return dataStore.data
            .map { preferences -> RoomViewMode.entries.firstOrNull { it.name == preferences[key] } ?: RoomViewMode.Threads }
            .distinctUntilChanged()
    }

    override suspend fun setMode(roomId: RoomId, mode: RoomViewMode) {
        dataStore.edit { it[stringPreferencesKey(roomId.value)] = mode.name }
    }
}
