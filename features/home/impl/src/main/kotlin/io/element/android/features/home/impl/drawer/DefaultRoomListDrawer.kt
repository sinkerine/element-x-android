/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.drawer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.home.api.RoomListDrawer
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultRoomListDrawer(
    private val presenter: RoomListDrawerPresenter,
) : RoomListDrawer {
    private val openState = MutableStateFlow(false)
    override val isOpen = openState.asStateFlow()
    private var available = true

    override fun open() {
        if (!available || isOpen.value) return
        openState.value = true
    }

    override fun close() {
        if (!isOpen.value) return
        openState.value = false
    }

    internal fun setAvailable(isAvailable: Boolean) {
        available = isAvailable
        if (!available) openState.value = false
    }

    @Composable
    override fun Layout(
        isAvailable: Boolean,
        currentRoomId: RoomId?,
        onRoomClick: (RoomId) -> Unit,
        modifier: Modifier,
        content: @Composable () -> Unit,
    ) {
        val open by isOpen.collectAsState()
        SideEffect { setAvailable(isAvailable) }
        RoomListDrawerLayout(
            isEnabled = isAvailable,
            isOpen = isAvailable && open,
            onOpen = ::open,
            onClose = ::close,
            drawerBody = { bodyModifier ->
                val state = presenter.present(currentRoomId = currentRoomId)
                RoomListDrawerView(
                    state = state,
                    onRoomClick = onRoomClick,
                    modifier = bodyModifier,
                )
            },
            modifier = modifier,
            content = content,
        )
    }
}
