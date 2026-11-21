/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.textselection

import androidx.compose.runtime.Immutable
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContentWithAttachment
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemInteractiveUiContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.event.captionOrNull
import io.element.android.features.messages.impl.timeline.model.event.formattedCaptionOrNull
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId

@Immutable
sealed interface SelectableContent {
    val formattedText: CharSequence
    val plainText: String

    @Immutable data class TextMessage(override val formattedText: CharSequence, override val plainText: String) : SelectableContent

    @Immutable data class Caption(override val formattedText: CharSequence, override val plainText: String) : SelectableContent
}

@Immutable data class MessageTextSelectionTarget(val eventId: EventId?, val uniqueId: UniqueId, val content: SelectableContent)

fun TimelineItemEventContent.canSelectText(): Boolean = when (this) {
    is TimelineItemInteractiveUiContent -> false
    is TimelineItemTextBasedContent -> body.isNotBlank() || formattedBody.isNotBlank()
    is TimelineItemStickerContent,
    is TimelineItemVoiceContent -> false
    is TimelineItemEventContentWithAttachment,
    is TimelineItemGalleryContent,
    is TimelineItemAttachmentsContent -> !captionOrNull().isNullOrBlank()
    else -> false
}

fun TimelineItem.Event.toTextSelectionTarget(): MessageTextSelectionTarget? {
    if (!content.canSelectText()) return null
    val selectableContent = when (val itemContent = content) {
        is TimelineItemTextBasedContent -> SelectableContent.TextMessage(itemContent.formattedBody, itemContent.plainText)
        else -> {
            val caption = itemContent.captionOrNull() ?: return null
            SelectableContent.Caption(itemContent.formattedCaptionOrNull()?.takeIf { it.isNotBlank() } ?: caption, caption)
        }
    }
    return MessageTextSelectionTarget(eventId = eventId, uniqueId = id, content = selectableContent)
}
