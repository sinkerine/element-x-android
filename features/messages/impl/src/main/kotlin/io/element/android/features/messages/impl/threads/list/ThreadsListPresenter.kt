/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.threads.layout.StartedThreadsStore
import io.element.android.features.messages.impl.timeline.factories.event.TimelineItemContentFactory
import io.element.android.features.messages.impl.utils.messagesummary.MessageSummaryFormatter
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.room.threads.ThreadListItemEvent
import io.element.android.libraries.matrix.api.room.threads.ThreadListPaginationStatus
import io.element.android.libraries.matrix.ui.model.getAvatarData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

@Inject
class ThreadsListPresenter(
    private val room: JoinedRoom,
    private val timelineItemContentFactory: TimelineItemContentFactory,
    private val messageSummaryFormatter: MessageSummaryFormatter,
    private val dateFormatter: DateFormatter,
    private val startedThreadsStore: StartedThreadsStore,
) : Presenter<ThreadsListState> {
    @Composable
    override fun present(): ThreadsListState {
        val coroutineScope = rememberCoroutineScope()
        val threadsListService = room.threadsListService
        var isLoading by remember(threadsListService) { mutableStateOf(true) }
        var initialLoadFailed by remember(threadsListService) { mutableStateOf(false) }
        var paginationFailed by remember(threadsListService) { mutableStateOf(false) }
        var isPaginating by remember(threadsListService) { mutableStateOf(false) }

        val threads by produceState(initialValue = persistentListOf(), key1 = threadsListService, key2 = room.roomId) {
            combine(
                threadsListService.subscribeToItemUpdates(),
                startedThreadsStore.threadsFlow(room.roomId),
            ) { items, startedRoots ->
                items to startedRoots
            }.collect { (items, startedRoots) ->
                val serviceEventIds = items.mapTo(mutableSetOf()) { it.rootEvent.eventId }
                startedRoots.forEach { root ->
                    if (root.eventId in serviceEventIds) {
                        startedThreadsStore.remove(room.roomId, root.eventId)
                    }
                }
                val serviceRows = items.map { item ->
                    val rootTimelineEvent = item.rootEvent.content?.let {
                        timelineItemContentFactory.create(
                            itemContent = it,
                            eventId = item.rootEvent.eventId,
                            isEditable = false,
                            sender = item.rootEvent.senderId,
                            senderProfile = item.rootEvent.senderProfile,
                        )
                    }
                    val rootEventText = rootTimelineEvent?.let { messageSummaryFormatter.format(it) }

                    val latestTimelineEvent = item.latestEvent?.content?.let {
                        timelineItemContentFactory.create(
                            itemContent = it,
                            eventId = item.latestEvent!!.eventId,
                            isEditable = false,
                            sender = item.latestEvent!!.senderId,
                            senderProfile = item.latestEvent!!.senderProfile,
                        )
                    }
                    val latestEventText = latestTimelineEvent?.let { messageSummaryFormatter.format(it) }

                    val formattedTimestamp = dateFormatter.format(
                        timestamp = item.latestEvent?.timestamp ?: item.rootEvent.timestamp,
                        mode = DateFormatterMode.TimeOrDate,
                        useRelative = true,
                    )

                    ThreadListRowItem(
                        item = item,
                        rootEventText = rootEventText,
                        latestEventText = latestEventText,
                        formattedTimestamp = formattedTimestamp,
                    )
                }
                val startedRows = startedRoots
                    .filterNot { it.eventId in serviceEventIds }
                    .map { root ->
                        ThreadListRowItem(
                            item = ThreadListItem(
                                rootEvent = ThreadListItemEvent(
                                    eventId = root.eventId,
                                    senderId = root.senderId,
                                    senderProfile = root.senderProfile,
                                    isOwn = root.isOwn,
                                    content = null,
                                    timestamp = root.timestamp,
                                ),
                                latestEvent = null,
                                numberOfReplies = 0L,
                            ),
                            rootEventText = messageSummaryFormatter.format(root.content),
                            latestEventText = null,
                            formattedTimestamp = dateFormatter.format(
                                timestamp = root.timestamp,
                                mode = DateFormatterMode.TimeOrDate,
                                useRelative = true,
                            ),
                        )
                    }
                val mergedRows = if (startedRows.isEmpty()) {
                    serviceRows
                } else {
                    (startedRows + serviceRows).sortedByDescending { row ->
                        row.item.latestEvent?.timestamp ?: row.item.rootEvent.timestamp
                    }
                }
                if (mergedRows.isNotEmpty()) {
                    isLoading = false
                    initialLoadFailed = false
                }
                paginationFailed = false
                Timber.d("Received thread list update with ${items.size} service items and ${startedRows.size} started items")
                value = mergedRows.toImmutableList()
            }
        }

        // The service outlives this presenter: when coming back to the room, its loaded threads are shown immediately
        // and only an empty list loads the first page.
        LaunchedEffect(threadsListService) {
            if (threadsListService.subscribeToItemUpdates().first().isEmpty()) {
                threadsListService.paginate()
                    .onFailure {
                        Timber.w(it, "Failed to load thread list")
                        initialLoadFailed = true
                    }
            }
            isLoading = false
        }

        val paginationStatus by produceState<ThreadListPaginationStatus>(
            initialValue = ThreadListPaginationStatus.Idle(hasMoreToLoad = true),
            key1 = threadsListService
        ) {
            threadsListService
                .subscribeToPaginationUpdates()
                .collect { value = it }
        }

        val roomInfo by room.roomInfoFlow.collectAsState()

        val heroes by remember {
            derivedStateOf { roomInfo.heroes.map { it.getAvatarData(AvatarSize.CurrentUserTopBar) }.toImmutableList() }
        }

        fun handleEvent(event: ThreadsListEvent) {
            when (event) {
                ThreadsListEvent.Paginate,
                ThreadsListEvent.RetryPagination,
                -> {
                    val canPaginate = when (event) {
                        ThreadsListEvent.Paginate -> (paginationStatus as? ThreadListPaginationStatus.Idle)?.hasMoreToLoad == true
                        ThreadsListEvent.RetryPagination -> paginationFailed
                        ThreadsListEvent.RetryInitialLoad -> false
                    }
                    if (!isLoading && !isPaginating && canPaginate) {
                        coroutineScope.launch {
                            isPaginating = true
                            paginationFailed = false
                            Timber.d("Paginating thread list: $paginationStatus")
                            threadsListService.paginate()
                                .onFailure {
                                    Timber.w(it, "Failed to paginate thread list")
                                    paginationFailed = true
                                }
                            isPaginating = false
                        }
                    } else {
                        Timber.d("Not paginating, current status: $paginationStatus")
                    }
                }
                ThreadsListEvent.RetryInitialLoad -> if (initialLoadFailed) {
                    coroutineScope.launch {
                        initialLoadFailed = false
                        isLoading = true
                        threadsListService.paginate()
                            .onFailure {
                                Timber.w(it, "Failed to load thread list")
                                initialLoadFailed = true
                            }
                        isLoading = false
                    }
                }
            }
        }

        return ThreadsListState(
            threads = threads,
            roomId = room.roomId,
            roomName = roomInfo.name ?: room.roomId.value,
            roomAvatarUrl = roomInfo.avatarUrl,
            isRoomTombstoned = roomInfo.successorRoom != null,
            heroes = heroes,
            isLoading = isLoading,
            initialLoadFailed = initialLoadFailed,
            paginationFailed = paginationFailed,
            isPaginating = isPaginating,
            eventSink = ::handleEvent,
        )
    }
}
