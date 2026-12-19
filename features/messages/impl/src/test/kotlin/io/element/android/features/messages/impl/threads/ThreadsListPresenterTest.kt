/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.fixtures.aTimelineItemContentFactory
import io.element.android.features.messages.impl.messagesummary.FakeMessageSummaryFormatter
import io.element.android.features.messages.impl.threads.layout.InMemoryStartedThreadsStore
import io.element.android.features.messages.impl.threads.layout.StartedThreadRoot
import io.element.android.features.messages.impl.threads.layout.StartedThreadsStore
import io.element.android.features.messages.impl.threads.list.ThreadsListEvent
import io.element.android.features.messages.impl.threads.list.ThreadsListPresenter
import io.element.android.features.messages.impl.threads.list.aThreadListItem
import io.element.android.features.messages.impl.threads.list.aThreadListItemEvent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_NAME
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.threads.FakeThreadsListService
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ThreadsListPresenterTest {
    @Test
    fun `present - initial state`() = runTest {
        createThreadsListPresenter().test {
            var state = awaitItem()
            assertThat(state.roomId).isEqualTo(A_ROOM_ID)
            assertThat(state.roomName).isEqualTo(A_ROOM_NAME)
            assertThat(state.roomAvatarUrl).isEqualTo(AN_AVATAR_URL)
            while (state.isLoading) state = awaitItem()
            assertThat(state.threads).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `present - paginate`() = runTest {
        val paginateRecorder = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val threadsListService = FakeThreadsListService(paginate = paginateRecorder)
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room).test {
            var initialItem = awaitItem()
            while (initialItem.isLoading) initialItem = awaitItem()

            // Pagination is automatically triggered on start, so we should have one call to paginate already
            paginateRecorder.assertions().isCalledOnce()

            initialItem.eventSink(ThreadsListEvent.Paginate)
            runCurrent()

            // Simulate a pagination result
            threadsListService.emit(listOf(aThreadListItem()))

            // We should have a second call to paginate after the event is sent
            paginateRecorder.assertions().isCalledExactly(2)

            // And we receive the new items
            var updatedState = awaitItem()
            while (updatedState.threads.isEmpty()) updatedState = awaitItem()
            assertThat(updatedState.threads).isNotEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - already loaded threads are shown without loading the next page`() = runTest {
        val paginateRecorder = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val threadsListService = FakeThreadsListService(
            items = MutableStateFlow(listOf(aThreadListItem())),
            paginate = paginateRecorder,
        )
        createThreadsListPresenter(FakeJoinedRoom(threadsListService = threadsListService)).test {
            var state = awaitItem()
            while (state.isLoading || state.threads.isEmpty()) state = awaitItem()
            assertThat(state.threads).hasSize(1)
            paginateRecorder.assertions().isNeverCalled()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - initial load can be retried`() = runTest {
        var shouldFail = true
        var attempts = 0
        val service = FakeThreadsListService(
            paginate = {
                attempts++
                if (shouldFail) Result.failure(IllegalStateException()) else Result.success(Unit)
            },
        )
        createThreadsListPresenter(FakeJoinedRoom(threadsListService = service)).test {
            var state = awaitItem()
            while (!state.initialLoadFailed) state = awaitItem()
            assertThat(attempts).isEqualTo(1)
            shouldFail = false
            state.eventSink(ThreadsListEvent.RetryInitialLoad)
            do {
                state = awaitItem()
            } while (state.isLoading || state.initialLoadFailed)
            assertThat(attempts).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - pagination failure can be retried`() = runTest {
        var attempts = 0
        val service = FakeThreadsListService(
            paginate = {
                attempts++
                if (attempts == 2) Result.failure(IllegalStateException()) else Result.success(Unit)
            },
        )
        createThreadsListPresenter(FakeJoinedRoom(threadsListService = service)).test {
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()
            service.emit(listOf(aThreadListItem()))
            while (state.threads.isEmpty()) state = awaitItem()
            state.eventSink(ThreadsListEvent.Paginate)
            while (!state.paginationFailed) state = awaitItem()
            assertThat(state.threads).isNotEmpty()
            state.eventSink(ThreadsListEvent.RetryPagination)
            do {
                state = awaitItem()
            } while (state.isPaginating || state.paginationFailed)
            assertThat(attempts).isEqualTo(3)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - started thread root appears in the list and is deduplicated once server returns it`() = runTest {
        val startedThreadsStore = InMemoryStartedThreadsStore()
        val threadsListService = FakeThreadsListService()
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room = room, startedThreadsStore = startedThreadsStore).test {
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()
            assertThat(state.threads).isEmpty()

            startedThreadsStore.record(
                roomId = A_ROOM_ID,
                root = StartedThreadRoot(
                    eventId = AN_EVENT_ID_2,
                    senderId = A_USER_ID,
                    senderProfile = ProfileDetails.Ready(
                        displayName = "Alice",
                        displayNameAmbiguous = false,
                        avatarUrl = null,
                        displayedStatus = null,
                    ),
                    isOwn = true,
                    content = aTimelineItemTextContent(body = "New thread"),
                    timestamp = 2_000L,
                ),
            )
            while (state.threads.isEmpty()) state = awaitItem()
            assertThat(state.threads).hasSize(1)
            assertThat(state.threads.first().item.rootEvent.eventId).isEqualTo(AN_EVENT_ID_2)
            assertThat(state.threads.first().item.numberOfReplies).isEqualTo(0L)
            assertThat(state.threads.first().item.latestEvent).isNull()

            // Existing older thread from the server appears below the newer started thread.
            val olderServerThread = aThreadListItem(
                rootEvent = aThreadListItemEvent(threadId = AN_EVENT_ID.toThreadId(), timestamp = 1_000L),
                latestEvent = aThreadListItemEvent(threadId = AN_EVENT_ID.toThreadId(), timestamp = 1_500L),
                numberOfReplies = 2L,
            )
            threadsListService.emit(listOf(olderServerThread))
            while (state.threads.size != 2) state = awaitItem()
            assertThat(state.threads.map { it.item.rootEvent.eventId }).containsExactly(AN_EVENT_ID_2, AN_EVENT_ID).inOrder()

            // Once the started thread gets a reply from the server, it is deduplicated and shows the server summary.
            val repliedServerThread = aThreadListItem(
                rootEvent = aThreadListItemEvent(threadId = AN_EVENT_ID_2.toThreadId(), timestamp = 2_000L),
                latestEvent = aThreadListItemEvent(threadId = AN_EVENT_ID_2.toThreadId(), timestamp = 3_000L),
                numberOfReplies = 1L,
            )
            threadsListService.emit(listOf(repliedServerThread, olderServerThread))
            while (state.threads.first().item.numberOfReplies != 1L) state = awaitItem()
            assertThat(state.threads).hasSize(2)
            assertThat(state.threads.first().item.rootEvent.eventId).isEqualTo(AN_EVENT_ID_2)
            assertThat(state.threads.first().item.numberOfReplies).isEqualTo(1L)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createThreadsListPresenter(
        room: FakeJoinedRoom = FakeJoinedRoom(),
        startedThreadsStore: StartedThreadsStore = InMemoryStartedThreadsStore(),
    ): ThreadsListPresenter {
        return ThreadsListPresenter(
            room = room,
            timelineItemContentFactory = aTimelineItemContentFactory(),
            messageSummaryFormatter = FakeMessageSummaryFormatter(),
            dateFormatter = FakeDateFormatter(),
            startedThreadsStore = startedThreadsStore,
        )
    }
}
