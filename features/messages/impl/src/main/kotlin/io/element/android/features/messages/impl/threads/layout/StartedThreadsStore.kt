/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.layout

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * A root message sent from the Threads-mode composer before it has received its first reply.
 * Matrix's /threads endpoint only returns roots with at least one m.thread reply, so these are
 * kept locally until the server's thread list includes them.
 */
data class StartedThreadRoot(
    val eventId: EventId,
    val senderId: UserId,
    val senderProfile: ProfileDetails,
    val isOwn: Boolean,
    val content: TimelineItemEventContent,
    val timestamp: Long,
)

interface StartedThreadsStore {
    fun threadsFlow(roomId: RoomId): Flow<List<StartedThreadRoot>>
    fun record(roomId: RoomId, root: StartedThreadRoot)
    fun remove(roomId: RoomId, eventId: EventId)
}

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class InMemoryStartedThreadsStore : StartedThreadsStore {
    private val rootsByRoom = MutableStateFlow<Map<RoomId, Map<EventId, StartedThreadRoot>>>(emptyMap())

    override fun threadsFlow(roomId: RoomId): Flow<List<StartedThreadRoot>> = rootsByRoom
        .map { it[roomId]?.values?.toList().orEmpty() }
        .distinctUntilChanged()

    override fun record(roomId: RoomId, root: StartedThreadRoot) {
        rootsByRoom.update { current ->
            val roomRoots = current[roomId].orEmpty()
            if (roomRoots[root.eventId] == root) {
                current
            } else {
                current + (roomId to (roomRoots + (root.eventId to root)))
            }
        }
    }

    override fun remove(roomId: RoomId, eventId: EventId) {
        rootsByRoom.update { current ->
            val roomRoots = current[roomId] ?: return@update current
            if (eventId !in roomRoots) return@update current
            val updatedRoomRoots = roomRoots - eventId
            if (updatedRoomRoots.isEmpty()) {
                current - roomId
            } else {
                current + (roomId to updatedRoomRoots)
            }
        }
    }
}
