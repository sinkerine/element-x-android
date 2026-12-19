/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.PinUnpinAction
import io.element.android.appconfig.MessageComposerConfig
import io.element.android.features.location.api.live.ActiveLiveLocationShareManager
import io.element.android.features.location.api.live.isCurrentlySharing
import io.element.android.features.messages.api.timeline.HtmlConverterProvider
import io.element.android.features.messages.impl.MessagesState.Threads
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.model.TimelineItemAction
import io.element.android.features.messages.impl.crypto.identity.IdentityChangeState
import io.element.android.features.messages.impl.link.LinkState
import io.element.android.features.messages.impl.messagecomposer.MessageComposerEvent
import io.element.android.features.messages.impl.messagecomposer.MessageComposerState
import io.element.android.features.messages.impl.pinned.banner.PinnedMessagesBannerState
import io.element.android.features.messages.impl.textselection.MessageTextSelectionTarget
import io.element.android.features.messages.impl.textselection.toTextSelectionTarget
import io.element.android.features.messages.impl.threads.layout.RoomViewMode
import io.element.android.features.messages.impl.threads.layout.RoomViewModeStore
import io.element.android.features.messages.impl.threads.layout.StartedThreadRoot
import io.element.android.features.messages.impl.threads.layout.StartedThreadsStore
import io.element.android.features.messages.impl.threads.layout.ThreadsLayoutState
import io.element.android.features.messages.impl.threads.list.ThreadsListPresenter
import io.element.android.features.messages.impl.timeline.MarkAsFullyRead
import io.element.android.features.messages.impl.timeline.SelectionAction
import io.element.android.features.messages.impl.timeline.SelectionState
import io.element.android.features.messages.impl.timeline.TimelineController
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineState
import io.element.android.features.messages.impl.timeline.components.customreaction.CustomReactionState
import io.element.android.features.messages.impl.timeline.components.reactionsummary.ReactionSummaryState
import io.element.android.features.messages.impl.timeline.components.receipt.bottomsheet.ReadReceiptBottomSheetState
import io.element.android.features.messages.impl.timeline.isSelectionModeActive
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.captionOrNull
import io.element.android.features.messages.impl.timeline.model.event.htmlCaptionOrNull
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.features.messages.impl.timeline.selectedEventIdsInTimelineOrder
import io.element.android.features.messages.impl.voicemessages.composer.DefaultVoiceMessageComposerPresenter
import io.element.android.features.roomcall.api.RoomCallState
import io.element.android.features.roommembermoderation.api.RoomMemberModerationEvent
import io.element.android.features.roommembermoderation.api.RoomMemberModerationState
import io.element.android.libraries.androidutils.clipboard.ClipboardHelper
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.encryption.identity.IdentityState
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.history.RoomHistoryVisibility
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.SendTarget
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.ui.messages.reply.map
import io.element.android.libraries.matrix.ui.model.dmUserStatus
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.room.getDirectRoomMember
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

@AssistedInject
class MessagesPresenter(
    @Assisted private val navigator: MessagesNavigator,
    private val room: JoinedRoom,
    @Assisted private val composerPresenter: Presenter<MessageComposerState>,
    voiceMessageComposerPresenterFactory: DefaultVoiceMessageComposerPresenter.Factory,
    @Assisted private val timelinePresenter: Presenter<TimelineState>,
    private val timelineProtectionPresenter: Presenter<TimelineProtectionState>,
    private val identityChangeStatePresenter: Presenter<IdentityChangeState>,
    private val linkPresenter: Presenter<LinkState>,
    @Assisted private val actionListPresenter: Presenter<ActionListState>,
    private val customReactionPresenter: Presenter<CustomReactionState>,
    private val reactionSummaryPresenter: Presenter<ReactionSummaryState>,
    private val readReceiptBottomSheetPresenter: Presenter<ReadReceiptBottomSheetState>,
    private val pinnedMessagesBannerPresenter: Presenter<PinnedMessagesBannerState>,
    private val roomCallStatePresenter: Presenter<RoomCallState>,
    private val roomMemberModerationPresenter: Presenter<RoomMemberModerationState>,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val dispatchers: CoroutineDispatchers,
    private val clipboardHelper: ClipboardHelper,
    private val htmlConverterProvider: HtmlConverterProvider,
    private val buildMeta: BuildMeta,
    @Assisted private val timelineController: TimelineController,
    private val permalinkParser: PermalinkParser,
    private val analyticsService: AnalyticsService,
    private val encryptionService: EncryptionService,
    private val featureFlagService: FeatureFlagService,
    private val addRecentEmoji: AddRecentEmoji,
    private val markAsFullyRead: MarkAsFullyRead,
    private val liveLocationShareManager: ActiveLiveLocationShareManager,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val threadsListPresenter: ThreadsListPresenter,
    private val roomViewModeStore: RoomViewModeStore,
    private val startedThreadsStore: StartedThreadsStore,
) : Presenter<MessagesState> {
    @AssistedFactory
    interface Factory {
        fun create(
            navigator: MessagesNavigator,
            composerPresenter: Presenter<MessageComposerState>,
            timelinePresenter: Presenter<TimelineState>,
            actionListPresenter: Presenter<ActionListState>,
            timelineController: TimelineController,
        ): MessagesPresenter
    }

    private val voiceMessageComposerPresenter = voiceMessageComposerPresenterFactory.create(
        timelineMode = timelineController.mainTimelineMode()
    )

    private val markingAsReadAndExiting = AtomicBoolean(false)

    // A thread's own timeline has no Threads | Timeline layout. The mode never changes for a presenter instance.
    private val hasThreadsLayout = timelineController.mainTimelineMode() !is Timeline.Mode.Thread

    @Composable
    override fun present(): MessagesState {
        htmlConverterProvider.Update()

        val coroutineScope = rememberCoroutineScope()
        val roomInfo by room.roomInfoFlow.collectAsState()
        val localCoroutineScope = rememberCoroutineScope()
        val composerState = composerPresenter.present()
        val voiceMessageComposerState = voiceMessageComposerPresenter.present()
        val timelineState = timelinePresenter.present()
        val timelineProtectionState = timelineProtectionPresenter.present()
        val identityChangeState = identityChangeStatePresenter.present()
        val actionListState = actionListPresenter.present()
        val linkState = linkPresenter.present()
        val customReactionState = customReactionPresenter.present()
        val reactionSummaryState = reactionSummaryPresenter.present()
        val readReceiptBottomSheetState = readReceiptBottomSheetPresenter.present()
        val pinnedMessagesBannerState = pinnedMessagesBannerPresenter.present()
        val roomCallState = roomCallStatePresenter.present()
        val roomMemberModerationState = roomMemberModerationPresenter.present()
        val threadsLayout = if (hasThreadsLayout) {
            val threadsListState = threadsListPresenter.present()
            val mode by remember { roomViewModeStore.modeFlow(room.roomId) }.collectAsState(initial = RoomViewMode.Threads)
            TrackStartedThreadRoots(
                timelineItems = timelineState.timelineItems,
                isThreadsMode = mode == RoomViewMode.Threads,
            )
            ThreadsLayoutState(mode = mode, threadsList = threadsListState)
        } else {
            null
        }

        val isCurrentlySharingLiveLocationInRoom by remember { liveLocationShareManager.isCurrentlySharing(room.roomId) }.collectAsState()

        val userEventPermissions by room.permissionsAsState(UserEventPermissions.DEFAULT) { perms ->
            perms.userEventPermissions()
        }

        val roomAvatar by remember {
            derivedStateOf { roomInfo.avatarData() }
        }
        val heroes by remember {
            derivedStateOf { roomInfo.heroes().toImmutableList() }
        }

        var hasDismissedInviteDialog by rememberSaveable {
            mutableStateOf(false)
        }
        LaunchedEffect(Unit) {
            // Remove the unread flag on entering but don't send read receipts
            // as those will be handled by the timeline.
            withContext(dispatchers.io) {
                room.setUnreadFlag(isUnread = false)

                // If for some reason the encryption state is unknown, fetch it
                if (roomInfo.isEncrypted == null) {
                    room.getUpdatedIsEncrypted()
                }
            }
        }

        val inviteProgress = remember { mutableStateOf<AsyncData<Unit>>(AsyncData.Uninitialized) }
        var showReinvitePrompt by remember { mutableStateOf(false) }
        val composerHasFocus by remember { derivedStateOf { composerState.textEditorState.hasFocus() } }
        LaunchedEffect(hasDismissedInviteDialog, composerHasFocus, roomInfo) {
            withContext(dispatchers.io) {
                showReinvitePrompt = !hasDismissedInviteDialog && composerHasFocus && roomInfo.isDm && roomInfo.activeMembersCount == 1L
            }
        }

        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()

        var dmUserVerificationState by remember { mutableStateOf<IdentityState?>(null) }

        val membersState by room.membersStateFlow.collectAsState()
        val dmRoomMember by room.getDirectRoomMember(membersState)
        val roomMemberIdentityStateChanges = identityChangeState.roomMemberIdentityStateChanges

        // The top bar should show a "history" icon if:
        //   * The room is encrypted, and:
        //   * The room's history_visibility allows future users to see content.
        val topBarSharedHistoryIcon = roomInfo.sharedHistoryIcon()

        LifecycleResumeEffect(dmRoomMember, roomInfo.isEncrypted) {
            if (roomInfo.isEncrypted == true) {
                val dmRoomMemberId = dmRoomMember?.userId
                localCoroutineScope.launch {
                    dmRoomMemberId?.let { userId ->
                        dmUserVerificationState = roomMemberIdentityStateChanges.find { it.identityRoomMember.userId == userId }?.identityState
                            ?: encryptionService.getUserIdentity(userId).getOrNull()
                    }
                }
            }
            onPauseOrDispose {}
        }

        val redactEventAction = remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.Uninitialized) }
        val textSelectionTarget = remember { mutableStateOf<MessageTextSelectionTarget?>(null) }

        LaunchedEffect(timelineState.timelineItems, timelineState.isSelectionModeActive, textSelectionTarget.value?.uniqueId) {
            if (timelineState.isSelectionModeActive) {
                textSelectionTarget.value = null
            } else {
                val currentTarget = textSelectionTarget.value
                if (currentTarget != null) {
                    val liveEvent = timelineState.timelineItems.findEventByUniqueId(currentTarget.uniqueId)
                    if (liveEvent != null) {
                        val refreshed = liveEvent.toTextSelectionTarget()
                        if (refreshed == null) {
                            textSelectionTarget.value = null
                        } else if (refreshed.content != currentTarget.content) {
                            textSelectionTarget.value = refreshed
                        }
                    }
                }
            }
        }

        fun handleEvent(event: MessagesEvent) {
            when (event) {
                is MessagesEvent.HandleAction -> {
                    localCoroutineScope.handleTimelineAction(
                        action = event.action,
                        targetEvent = event.event,
                        composerState = composerState,
                        enableTextFormatting = composerState.showTextFormatting,
                        timelineState = timelineState,
                        timelineProtectionState = timelineProtectionState,
                        redactEventAction = redactEventAction,
                        textSelectionTarget = textSelectionTarget,
                    )
                }
                is MessagesEvent.ConfirmSelectionAction -> {
                    val selection = timelineState.selectionState as? SelectionState.Active
                    if (selection != null) {
                        when (selection.action) {
                            SelectionAction.Forward -> {
                                navigator.forwardEvents(timelineState.selectedEventIdsInTimelineOrder())
                            }
                        }
                    }
                }
                is MessagesEvent.ConfirmRedact -> {
                    val confirming = redactEventAction.value as? MessagesState.ConfirmingRedaction
                    redactEventAction.value = AsyncAction.Uninitialized
                    if (confirming != null) {
                        localCoroutineScope.launch {
                            redact(confirming.eventId.toEventOrTransactionId(), event.reason?.takeIf { it.isNotBlank() })
                        }
                    }
                }
                MessagesEvent.CancelRedact -> {
                    redactEventAction.value = AsyncAction.Uninitialized
                }
                is MessagesEvent.ToggleReaction -> {
                    localCoroutineScope.toggleReaction(event.emoji, event.eventOrTransactionId)
                }
                is MessagesEvent.InviteDialogDismissed -> {
                    hasDismissedInviteDialog = true

                    if (event.action == InviteDialogAction.Invite) {
                        localCoroutineScope.reinviteOtherUser(inviteProgress)
                    }
                }
                is MessagesEvent.OnUserClicked -> {
                    roomMemberModerationState.eventSink(RoomMemberModerationEvent.ShowActionsForUser(event.user))
                }
                MessagesEvent.StopLiveLocationShare -> {
                    localCoroutineScope.launch {
                        liveLocationShareManager.stopShare(room.roomId)
                            .onFailure {
                                Timber.e(it, "Failed to stop live location share for roomId=${room.roomId}")
                                snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                            }
                    }
                }
                MessagesEvent.ShowLiveLocationShare -> {
                    navigator.navigateToCurrentLiveLocation()
                }
                MessagesEvent.DismissTextSelection -> {
                    textSelectionTarget.value = null
                }
                is MessagesEvent.SetRoomViewMode -> localCoroutineScope.launch {
                    roomViewModeStore.setMode(room.roomId, event.mode)
                }
                is MessagesEvent.OpenThread -> navigator.navigateToThread(event.threadId, null)
                is MessagesEvent.CopySelectedText -> {
                    clipboardHelper.copyPlainText(event.text) {
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_copied_to_clipboard))
                    }
                }
                is MessagesEvent.MarkAsFullyReadAndExit -> if (!markingAsReadAndExiting.getAndSet(true)) {
                    coroutineScope.launch {
                        val latestEventId = room.liveTimeline.getLatestEventId().getOrElse {
                            Timber.w(it, "Failed to get latest event id to mark as fully read")
                            null
                        }
                        latestEventId?.let { eventId ->
                            sessionCoroutineScope.launch {
                                markAsFullyRead(room.roomId, eventId)
                            }
                        }
                        navigator.close()
                    }.invokeOnCompletion {
                        markingAsReadAndExiting.set(false)
                    }
                }
            }
        }

        return MessagesState(
            roomId = room.roomId,
            roomName = roomInfo.name,
            roomAvatar = roomAvatar,
            heroes = heroes,
            userEventPermissions = userEventPermissions,
            composerState = composerState,
            voiceMessageComposerState = voiceMessageComposerState,
            timelineState = timelineState,
            timelineProtectionState = timelineProtectionState,
            identityChangeState = identityChangeState,
            linkState = linkState,
            actionListState = actionListState,
            customReactionState = customReactionState,
            reactionSummaryState = reactionSummaryState,
            readReceiptBottomSheetState = readReceiptBottomSheetState,
            snackbarMessage = snackbarMessage,
            inviteProgress = inviteProgress.value,
            showReinvitePrompt = showReinvitePrompt,
            enableTextFormatting = MessageComposerConfig.ENABLE_RICH_TEXT_EDITING,
            roomCallState = roomCallState,
            appName = buildMeta.applicationName,
            pinnedMessagesBannerState = pinnedMessagesBannerState,
            dmUserVerificationState = dmUserVerificationState,
            dmUserStatus = roomInfo.dmUserStatus(),
            roomMemberModerationState = roomMemberModerationState,
            topBarSharedHistoryIcon = topBarSharedHistoryIcon,
            successorRoom = roomInfo.successorRoom,
            threads = Threads(
                hasThreads = threadsLayout?.threadsList?.threads?.isNotEmpty() == true,
                // TODO calculate this properly based on the thread list and the read state of each thread
                hasUnreadThreads = false,
            ),
            showLiveLocationShareBanner = isCurrentlySharingLiveLocationInRoom &&
                timelineState.timelineMode !is Timeline.Mode.Thread &&
                !timelineState.isSelectionModeActive,
            redactEventAction = redactEventAction.value,
            textSelectionTarget = textSelectionTarget.value,
            threadsLayout = threadsLayout,
            eventSink = ::handleEvent,
        )
    }

    /**
     * Records messages sent from the Threads-mode composer in [startedThreadsStore] once the server assigns
     * an event ID, so the new 0-reply thread appears in the thread list immediately instead of waiting for a reply.
     */
    @Composable
    private fun TrackStartedThreadRoots(timelineItems: List<TimelineItem>, isThreadsMode: Boolean) {
        val startedThreads by remember(room.roomId) {
            startedThreadsStore.threadsFlow(room.roomId)
        }.collectAsState(initial = emptyList())
        var knownLocalEchoIds by remember(room.roomId) { mutableStateOf<Set<UniqueId>?>(null) }
        var pendingRootIds by remember(room.roomId) { mutableStateOf<Set<UniqueId>>(emptySet()) }

        LaunchedEffect(timelineItems, isThreadsMode, startedThreads) {
            if (startedThreads.isNotEmpty() && timelineItems.isNotEmpty()) {
                val eventsById = buildMap {
                    for (item in timelineItems) {
                        val event = item as? TimelineItem.Event ?: continue
                        event.resolvedEventId()?.let { put(it, event) }
                    }
                }
                for (started in startedThreads) {
                    val event = eventsById[started.eventId] ?: continue
                    if (event.content is TimelineItemRedactedContent) {
                        startedThreadsStore.remove(room.roomId, started.eventId)
                    } else {
                        val updated = event.toStartedThreadRoot(started.eventId)
                        if (updated != started) {
                            startedThreadsStore.record(room.roomId, updated)
                        }
                    }
                }
            }

            // Wait for the first loaded items, so that echoes still unsent from earlier are known rather than new.
            if (timelineItems.isEmpty()) return@LaunchedEffect
            val localEchoIds = timelineItems.mapNotNullTo(mutableSetOf()) { item ->
                (item as? TimelineItem.Event)?.takeIf { it.isMine && !it.isRemote }?.id
            }
            val known = knownLocalEchoIds
            knownLocalEchoIds = localEchoIds

            val updatedPending = pendingRootIds.toMutableSet()
            if (isThreadsMode && known != null) {
                for (id in localEchoIds) {
                    if (id !in known) {
                        updatedPending.add(id)
                    }
                }
            }
            val iterator = updatedPending.iterator()
            while (iterator.hasNext()) {
                val pendingId = iterator.next()
                val root = timelineItems.findEventByUniqueId(pendingId)
                if (root == null) {
                    iterator.remove()
                } else {
                    val rootEventId = root.resolvedEventId()
                    if (rootEventId != null) {
                        iterator.remove()
                        if (root.content !is TimelineItemRedactedContent) {
                            startedThreadsStore.record(room.roomId, root.toStartedThreadRoot(rootEventId))
                        }
                    }
                }
            }
            pendingRootIds = updatedPending
        }
    }

    private fun TimelineItem.Event.resolvedEventId(): EventId? =
        eventId ?: (localSendState as? LocalEventSendState.Sent)?.eventId

    private fun TimelineItem.Event.toStartedThreadRoot(eventId: EventId): StartedThreadRoot = StartedThreadRoot(
        eventId = eventId,
        senderId = senderId,
        senderProfile = senderProfile,
        isOwn = isMine,
        content = content,
        timestamp = sentTimeMillis,
    )

    private fun RoomInfo.sharedHistoryIcon(): SharedHistoryIcon {
        if (isEncrypted == true) {
            if (historyVisibility == RoomHistoryVisibility.Shared) {
                return SharedHistoryIcon.SHARED
            } else if (historyVisibility == RoomHistoryVisibility.WorldReadable) {
                return SharedHistoryIcon.WORLD_READABLE
            }
        }

        return SharedHistoryIcon.NONE
    }

    private fun RoomInfo.avatarData(): AvatarData {
        return AvatarData(
            id = id.value,
            name = name,
            url = avatarUrl,
            size = AvatarSize.TimelineRoom
        )
    }

    private fun RoomInfo.heroes(): List<AvatarData> {
        return heroes.map { user ->
            user.getAvatarData(size = AvatarSize.TimelineRoom)
        }
    }

    private fun CoroutineScope.handleTimelineAction(
        action: TimelineItemAction,
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        timelineProtectionState: TimelineProtectionState,
        enableTextFormatting: Boolean,
        timelineState: TimelineState,
        redactEventAction: MutableState<AsyncAction<Unit>>,
        textSelectionTarget: MutableState<MessageTextSelectionTarget?>,
    ) = launch {
        when (action) {
            TimelineItemAction.CopyText -> handleCopyContents(targetEvent)
            TimelineItemAction.CopyCaption -> handleCopyCaption(targetEvent)
            TimelineItemAction.SelectText -> {
                Timber.v("Open text selection for event=${targetEvent.eventId ?: targetEvent.id}")
                textSelectionTarget.value = timelineState.timelineItems.findEventByUniqueId(targetEvent.id)?.toTextSelectionTarget()
            }
            TimelineItemAction.CopyLink -> handleCopyLink(targetEvent)
            TimelineItemAction.Redact -> handleActionRedact(targetEvent, redactEventAction)
            TimelineItemAction.Edit,
            TimelineItemAction.EditPoll -> handleActionEdit(targetEvent, composerState, enableTextFormatting)
            TimelineItemAction.AddCaption -> handleActionAddCaption(targetEvent, composerState)
            TimelineItemAction.EditCaption -> handleActionEditCaption(targetEvent, composerState, enableTextFormatting)
            TimelineItemAction.RemoveCaption -> handleRemoveCaption(targetEvent)
            TimelineItemAction.Reply -> handleActionReply(targetEvent, composerState, timelineProtectionState)
            TimelineItemAction.ReplyInThread -> {
                val displayThreads = featureFlagService.isFeatureEnabled(FeatureFlags.Threads)
                if (displayThreads) {
                    // Get either the thread id this event is in, or the event id if it's not in a thread so we can start one
                    val threadId = when (targetEvent.threadInfo) {
                        is TimelineItemThreadInfo.ThreadResponse -> targetEvent.threadInfo.threadRootId
                        is TimelineItemThreadInfo.ThreadRoot, null -> targetEvent.eventId?.toThreadId()
                    } ?: return@launch
                    navigator.navigateToThread(threadId, null)
                } else {
                    handleActionReply(targetEvent, composerState, timelineProtectionState)
                }
            }
            TimelineItemAction.ViewSource -> handleShowDebugInfoAction(targetEvent)
            TimelineItemAction.Forward -> {
                val eventId = targetEvent.eventId ?: return@launch
                textSelectionTarget.value = null
                timelineState.eventSink(TimelineEvent.EnterSelectionMode(SelectionAction.Forward, eventId))
            }
            TimelineItemAction.ReportContent -> handleReportAction(targetEvent)
            TimelineItemAction.EndPoll -> handleEndPollAction(targetEvent, timelineState)
            TimelineItemAction.Pin -> handlePinAction(targetEvent)
            TimelineItemAction.Unpin -> handleUnpinAction(targetEvent)
            TimelineItemAction.ViewInTimeline -> Unit
            TimelineItemAction.RetrySending -> handleRetrySending(targetEvent)
            TimelineItemAction.AbortSending -> handleActionAbortSend(targetEvent)
        }
    }

    private suspend fun handleRetrySending(targetEvent: TimelineItem.Event) {
        val (sendTarget, _) = targetEvent.pendingSend() ?: return
        timelineController.retrySend(targetEvent.eventOrTransactionId, sendTarget)
            .onSuccess {
                Timber.d("Succeed to add the message back to the send queue")
            }
            .onFailure {
                Timber.e(it, "Failed to add the message back to the send queue")
            }
    }

    private suspend fun handleRemoveCaption(targetEvent: TimelineItem.Event) {
        timelineController.invokeOnCurrentTimeline {
            editCaption(
                eventOrTransactionId = targetEvent.eventOrTransactionId,
                caption = null,
                formattedCaption = null,
            )
        }
    }

    private suspend fun handlePinAction(targetEvent: TimelineItem.Event) {
        if (targetEvent.eventId == null) return
        analyticsService.capture(
            PinUnpinAction(
                from = PinUnpinAction.From.Timeline,
                kind = PinUnpinAction.Kind.Pin,
            )
        )
        timelineController.invokeOnCurrentTimeline {
            pinEvent(targetEvent.eventId)
                .onFailure {
                    Timber.e(it, "Failed to pin event ${targetEvent.eventId}")
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                }
        }
    }

    private suspend fun handleUnpinAction(targetEvent: TimelineItem.Event) {
        if (targetEvent.eventId == null) return
        analyticsService.capture(
            PinUnpinAction(
                from = PinUnpinAction.From.Timeline,
                kind = PinUnpinAction.Kind.Unpin,
            )
        )
        timelineController.invokeOnCurrentTimeline {
            unpinEvent(targetEvent.eventId)
                .onFailure {
                    Timber.e(it, "Failed to unpin event ${targetEvent.eventId}")
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                }
        }
    }

    private fun CoroutineScope.toggleReaction(
        emoji: String,
        eventOrTransactionId: EventOrTransactionId,
    ) = launch(dispatchers.io) {
        timelineController.invokeOnCurrentTimeline {
            toggleReaction(emoji, eventOrTransactionId)
                .flatMap { added -> if (added) addRecentEmoji(emoji) else Result.success(Unit) }
                .onFailure { Timber.e(it) }
        }
    }

    private fun CoroutineScope.reinviteOtherUser(inviteProgress: MutableState<AsyncData<Unit>>) = launch(dispatchers.io) {
        inviteProgress.value = AsyncData.Loading()
        runCatchingExceptions {
            val memberList = when (val memberState = room.membersStateFlow.value) {
                is RoomMembersState.Ready -> memberState.roomMembers
                is RoomMembersState.Error -> memberState.prevRoomMembers.orEmpty()
                else -> emptyList()
            }

            val member = memberList.first { it.userId != room.sessionId }
            room.inviteUserById(member.userId).onFailure { t ->
                Timber.e(t, "Failed to reinvite DM partner")
            }.getOrThrow()
        }.fold(
            onSuccess = {
                inviteProgress.value = AsyncData.Success(Unit)
            },
            onFailure = {
                inviteProgress.value = AsyncData.Failure(it)
            }
        )
    }

    private suspend fun handleActionRedact(event: TimelineItem.Event, redactEventAction: MutableState<AsyncAction<Unit>>) {
        val eventId = event.eventId
        if (eventId == null) {
            // The message (or its edit/redaction) was never sent, just remove it from the send queue.
            handleActionAbortSend(event)
        } else {
            redactEventAction.value = MessagesState.ConfirmingRedaction(eventId)
        }
    }

    private suspend fun handleActionAbortSend(event: TimelineItem.Event) {
        val sendTarget = event.pendingSend()?.first ?: SendTarget.Event
        timelineController.abortSend(event.eventOrTransactionId, sendTarget).onFailure { Timber.e(it) }
    }

    private suspend fun redact(eventOrTransactionId: EventOrTransactionId, reason: String?) {
        timelineController.invokeOnCurrentTimeline {
            redactEvent(eventOrTransactionId = eventOrTransactionId, reason = reason)
                .onFailure { Timber.e(it) }
        }
    }

    private fun handleActionEdit(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        enableTextFormatting: Boolean,
    ) {
        when (targetEvent.content) {
            is TimelineItemPollContent -> {
                if (targetEvent.eventId == null) return
                navigator.navigateToEditPoll(targetEvent.eventId)
            }
            else -> {
                val composerMode = MessageComposerMode.Edit(
                    targetEvent.eventOrTransactionId,
                    (targetEvent.content as? TimelineItemTextBasedContent)?.let {
                        if (enableTextFormatting) {
                            it.htmlBody ?: it.body
                        } else {
                            it.body
                        }
                    }.orEmpty(),
                )
                composerState.eventSink(
                    MessageComposerEvent.SetMode(composerMode)
                )
            }
        }
    }

    private suspend fun handleActionAddCaption(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
    ) {
        val composerMode = MessageComposerMode.EditCaption(
            eventOrTransactionId = targetEvent.eventOrTransactionId,
            content = "",
        )
        composerState.eventSink(
            MessageComposerEvent.SetMode(composerMode)
        )
    }

    private suspend fun handleActionEditCaption(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        enableTextFormatting: Boolean,
    ) {
        val composerMode = MessageComposerMode.EditCaption(
            eventOrTransactionId = targetEvent.eventOrTransactionId,
            content = if (enableTextFormatting) {
                targetEvent.content.htmlCaptionOrNull() ?: targetEvent.content.captionOrNull()
            } else {
                targetEvent.content.captionOrNull()
            }.orEmpty(),
        )
        composerState.eventSink(
            MessageComposerEvent.SetMode(composerMode)
        )
    }

    private suspend fun handleActionReply(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        timelineProtectionState: TimelineProtectionState,
    ) {
        if (targetEvent.eventId == null) return
        timelineController.invokeOnCurrentTimeline {
            val replyToDetails = loadReplyDetails(targetEvent.eventId).map(permalinkParser)
            val composerMode = MessageComposerMode.Reply(
                replyToDetails = replyToDetails,
                hideImage = timelineProtectionState.hideMediaContent(targetEvent.eventId, targetEvent.isMine),
            )
            composerState.eventSink(
                MessageComposerEvent.SetMode(composerMode)
            )
        }
    }

    private fun handleShowDebugInfoAction(event: TimelineItem.Event) {
        navigator.navigateToEventDebugInfo(event.eventId, event.debugInfo)
    }

    private fun handleReportAction(event: TimelineItem.Event) {
        if (event.eventId == null) return
        navigator.navigateToReportMessage(event.eventId, event.senderId)
    }

    private fun handleEndPollAction(
        event: TimelineItem.Event,
        timelineState: TimelineState,
    ) {
        event.eventId?.let { timelineState.eventSink(TimelineEvent.EndPoll(it)) }
    }

    private suspend fun handleCopyLink(event: TimelineItem.Event) {
        event.eventId ?: return
        room.getPermalinkFor(event.eventId).fold(
            onSuccess = { permalink ->
                clipboardHelper.copyPlainText(permalink) {
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_link_copied_to_clipboard))
                }
            },
            onFailure = {
                Timber.e(it, "Failed to get permalink for event ${event.eventId}")
                snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
            }
        )
    }

    private fun handleCopyContents(event: TimelineItem.Event) {
        val content = when (event.content) {
            is TimelineItemTextBasedContent -> event.content.body
            is TimelineItemStateContent -> event.content.body
            else -> return
        }
        clipboardHelper.copyPlainText(content) {
            snackbarDispatcher.post(SnackbarMessage(R.string.screen_room_timeline_message_copied))
        }
    }

    private fun handleCopyCaption(event: TimelineItem.Event) {
        val content = event.content.captionOrNull() ?: return
        clipboardHelper.copyPlainText(content) {
            snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_copied_to_clipboard))
        }
    }
}

private fun List<TimelineItem>.findEventByUniqueId(uniqueId: UniqueId): TimelineItem.Event? {
    for (item in this) {
        when (item) {
            is TimelineItem.Event -> if (item.id == uniqueId) return item
            is TimelineItem.GroupedEvents -> item.events.firstOrNull { it.id == uniqueId }?.let { return it }
            is TimelineItem.Virtual -> Unit
        }
    }
    return null
}
