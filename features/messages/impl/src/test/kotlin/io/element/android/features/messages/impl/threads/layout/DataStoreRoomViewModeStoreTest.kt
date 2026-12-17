/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.layout

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DataStoreRoomViewModeStoreTest {
    @Test
    fun `rooms default to Threads and remember each room's own choice`() = runTest {
        val store = DataStoreRoomViewModeStore(FakeMatrixClient(), FakePreferenceDataStoreFactory())
        assertThat(store.modeFlow(A_ROOM_ID).first()).isEqualTo(RoomViewMode.Threads)

        store.setMode(A_ROOM_ID, RoomViewMode.Timeline)

        assertThat(store.modeFlow(A_ROOM_ID).first()).isEqualTo(RoomViewMode.Timeline)
        assertThat(store.modeFlow(A_ROOM_ID_2).first()).isEqualTo(RoomViewMode.Threads)
    }
}
