# Plan: Message Partial Text Selection

**Status:** Approved (2026-11-20T23:31:03-08:00 PST)
**Branch / Base:** `just-leopard` (worktree `/home/sinkerine/.paseo/worktrees/3b36k2jo/just-leopard`), base `refs/remotes/origin/develop` (`6e1828c5bd`)
**Original request:** *"support select partial text in the messages like general text fields"*

---

## 1. Problem

In Element X Android, timeline messages and captions are rendered inside `MessageEventBubble` (`Modifier.combinedClickable`) using `EditorStyledText` (`io.element.android:wysiwyg-compose:2.42.1`, wrapping `EditorStyledTextView` / `AppCompatTextView`) — or `HtmlMessageContent` when the experimental `NewTimelineEventRenderer` flag is enabled. Neither renderer enables partial text selection: long-pressing a message opens `ActionListView` where the user can only copy the entire body (`Copy text`) or entire caption (`Copy caption`). Users cannot highlight and copy a substring (such as a code snippet, address, confirmation number, URL fragment, or quote) the way they can in standard Android text fields.

---

## 2. Scope and Exclusions

### In scope (enabled by default; no feature flag or Labs toggle)

Partial text selection is available for every message in a **room timeline** and **thread timeline** (`MessagesView` / `MessagesPresenter`) that displays selectable text:

- **Text-based messages** (`TimelineItemTextBasedContent` with non-blank body/formattedBody):
  - `TimelineItemTextContent` (plain text, formatted HTML — bold, italic, headings, lists, blockquotes, inline code, code blocks, links, mentions, maths spans, and long structured messages rendered in the timeline via `AnswerNavigationView`)
  - `TimelineItemNoticeContent` (including formatted HTML and `AnswerNavigationView`)
  - `TimelineItemEmoteContent` (`/me` emotes)
- **Displayed media / attachment captions** (where `captionOrNull()` is non-blank and the caption is actually rendered by `TimelineItemEventContentView`):
  - `TimelineItemImageContent`
  - `TimelineItemVideoContent`
  - `TimelineItemFileContent`
  - `TimelineItemAudioContent`
  - `TimelineItemGalleryContent`
  - `TimelineItemAttachmentsContent`
- **Both renderers:** Works identically whether `FeatureFlags.NewTimelineEventRenderer` is `false` (default `EditorStyledText`) or `true` (`HtmlMessageContent`), because `TimelineItemContentMessageFactory` always populates `formattedBody` and `formattedCaption`.

### Explicitly out of scope / excluded

- **Non-textual or non-selectable timeline items** (`Select text` action is omitted):
  - `TimelineItemRedactedContent` (redacted/deleted messages)
  - `TimelineItemEncryptedContent` (unable to decrypt / UTD)
  - `TimelineItemUnknownContent`
  - `TimelineItemStateContent` (membership / room-setting events)
  - `TimelineItemRtcNotificationContent`, `TimelineItemLegacyCallInviteContent`
  - `TimelineItemStickerContent`, `TimelineItemVoiceContent` (their captions are never displayed in `TimelineItemEventContentView`)
  - Uncaptioned media / file / audio / gallery / attachments
  - `TimelineItemLocationContent`, `TimelineItemPollContent`, `TimelineItemInteractiveUiContent`
- **Pinned messages list** (`PinnedMessagesListView`): `PinnedMessagesListTimelineActionPostProcessor` deliberately restricts actions to `ViewInTimeline`, `Unpin`, `Forward`, `ViewSource` (it does not expose `CopyText` or `CopyCaption`); users jump to the timeline to copy/select.
- **MediaViewer full-screen caption overlay** (`libraries/mediaviewer/impl`): out of scope for this change.
- **Hidden/blurred spoiler rendering (`data-mx-spoiler`):** Verified in the real codebase that Element X Android does **not** currently implement spoiler redaction or tap-to-reveal UI (`libraries/matrixui/.../ToHtmlDocument.kt` strips `<span>` / `data-mx-spoiler` in `CustomHtmlToDomParser.safeList`, and neither `wysiwyg` 2.42.1 nor `libraries/htmlrenderer` defines spoiler spans/nodes). Text inside `<span data-mx-spoiler>` is already displayed visibly in timeline bubbles today. Implementing spoiler blur/reveal is a separate feature and out of scope here. However, selection operates **strictly on the rendered visible `CharSequence`** (`formattedBody` / `formattedCaption`, never raw Markdown/HTML or hidden `<mx-reply>` fallback blocks), so no hidden DOM content leaks today, and any future unrevealed spoiler span can be filtered in the single `extractSelectablePlainText` boundary.
- **No SDK, API-module, or Gradle dependency changes:** All production code lives in `features/messages/impl` (plus one English string in `libraries/ui-strings/src/main/res/values/temporary.xml` and one `TestTag` in `libraries/testtags`).

---

## 3. Behaviour and Design Decisions

### 3.1 Interaction model comparison and chosen default

| Model | Pros | Cons / Risks |
| :--- | :--- | :--- |
| **A. Chosen default: `"Select text"` in Message Action Sheet → dedicated full-screen Activity-window selection overlay** | Preserves 100% of existing timeline gestures (long-press → Action Sheet, link/mention taps, swipe-to-reply, scroll). Gives generous `24.dp` horizontal margins clear of Android's system edge-back zone. Smooth native `ScrollView` edge auto-scroll for tall messages (>1 screen). Renders `AnswerNavigationView` messages as **one continuous selectable document** across headings and sections. Zero impact on `TimelineReadingPosition` (stable reading anchor) and zero `LazyColumn` view-recycling / orphaned floating `ActionMode` bugs. Compact diff (~260–340 production LOC). | Adds one lightweight modal overlay transition from the Action Sheet instead of selecting inside the narrow timeline bubble. |
| **B. Alternative: `"Select text"` in Action Sheet → in-place selectable mode inside the bubble** | Keeps surrounding messages visually in frame for short 1–3 line messages. | Outgoing bubbles hug the right screen edge (`78%` width), causing handle drags to collide with Android's edge-back gesture. Contradiction on tall messages: dismissing on scroll breaks dragging handles down a long message, while keeping selection on scroll risks orphaned `ActionMode` / recycled `AndroidView`. `AnswerNavigationView` is split into multiple `EditorStyledText` views (Android `TextView` cannot select across separate views; swapping to one view in-place jumps height and fights `TimelineReadingPosition`). Requires invasive plumbing across 10+ timeline files. |
| **C. Rejected: Direct long-press on message text** | Zero extra tap for selection. | Breaks long-press → Message Action Sheet (reactions, Reply, Forward, Edit, Pin, Redact, Report) on all text messages, and puts `TextView` focus/touch-mode overhead on every `LazyColumn` item. |

**Chosen default:** **Model A** — `"Select text"` in `ActionListView` opens a clean, Activity-window `MessageTextSelectionOverlay` in `MessagesView` that behaves identically to a general Android read-only text field.

### 3.2 User experience and UI design

1. **Entry (`ActionListView`):**
   - Long-press any eligible message (or use TalkBack's `"More options"` custom action) → `ActionListView` opens.
   - A new action **`Select text`** (`TimelineItemAction.SelectText`, `CommonStrings.action_select_text`, icon `CompoundDrawables.ic_compound_text_formatting`) appears immediately after `Copy text` / `Copy caption` in `TimelineItemActionComparator`.
   - Tapping `Select text` dismisses the action sheet and opens `MessageTextSelectionOverlay` for that message.
2. **Selection surface (`MessageTextSelectionOverlay`):**
   - Rendered as a full-screen `Surface` (`ElementTheme.colors.bgCanvasDefault`) layered inside `MessagesView`'s root `Box` above `ExpandableBottomSheetLayout`. Using the Activity window (rather than a `ModalBottomSheet` with drag-to-dismiss or a separate `Dialog` window) ensures Android's native teardrop selection handles, magnifier loupe, and floating `ActionMode` toolbar (`Copy`, `Share`, `Select all`, etc.) work reliably with zero drag conflicts.
   - **Top bar:** Compound `TopAppBar` with:
     - `navigationIcon`: Close icon button (`CompoundIcons.Close()`, `contentDescription = CommonStrings.action_close`, test tag `TestTags.messageTextSelectionClose`)
     - `title`: `"Select text"` (`CommonStrings.action_select_text`)
     - `actions`: `"Copy all"` icon button (`CompoundIcons.Copy()`, `contentDescription = CommonStrings.action_copy`) for 1-tap full visible copy and TalkBack convenience.
   - **Helper hint:** Single secondary line below the top bar (`"Touch and hold to select text"`, `ElementTheme.typography.fontBodySmRegular`, `ElementTheme.colors.textSecondary`, `24.dp` horizontal / `8.dp` vertical padding) followed by `HorizontalDivider()`.
   - **Selectable body:** A native Android `ScrollView` (`isFillViewport = true`, `clipToPadding = false`, `24.dp` horizontal / `16.dp` vertical padding) hosting `SelectableMessageTextView` (a small subclass of `EditorStyledTextView` / `AppCompatTextView`):
     - `isNativeCodeEnabled = false` (no Rust/JNI native wysiwyg editor overhead)
     - `setTextIsSelectable(true)`, `isFocusable = true`, `isFocusableInTouchMode = true`
     - `onLinkClickedListener = null`, `onLinkLongClickedListener = null` so long-pressing or double-tapping a link/mention selects text instead of launching a browser or profile
     - Styled identically to timeline text (`ElementTheme.typography.fontBodyLgRegular`, `ElementTheme.colors.textPrimary`, `ElementRichTextEditorStyle.textStyle()`, resolved mentions via `LocalMentionSpanUpdater`, and `withMathsMaxWidth` when maths spans are present)
     - Long-press or double-tap any word selects it and displays native start/end handles + floating system toolbar (`Copy`, `Share`, `Select all`, etc.); dragging handles near the top/bottom edges auto-scrolls the `ScrollView`.
   - **Snackbar visibility:** The overlay's `Scaffold` hosts a `SnackbarHost` bound to `snackbarHostState` (or shares copy confirmation) so `"Message copied"` / `"Copied to clipboard"` snackbars appear above the overlay when copying.
   - **Previews & Compose UI test mode:** When `LocalInspectionMode.current || LocalUiTestMode.current`, renders a Compose `SelectionContainer { Text(...) }` fallback inside a `verticalScroll` `Column` so `@PreviewsDayNight` screenshot tests and Compose UI tests run deterministically without AndroidView-in-Compose-test hangs (matching `TimelineItemTextView.kt:64`).
3. **Copy extraction (`extractSelectablePlainText`):**
   - `SelectableMessageTextView.onTextContextMenuItem(android.R.id.copy)` intercepts native Copy (including hardware Ctrl+C), extracts only the selected range `[min(selectionStart, selectionEnd), max(selectionStart, selectionEnd))` using `extractSelectablePlainText(text, start, end)`, invokes `onCopySelection(selected)`, and collapses the selection to `selectionEnd` (standard Android `TextView` behavior; the overlay stays open in case the user wants to copy another snippet).
   - `extractSelectablePlainText(source: CharSequence, start: Int, end: Int): String` ensures copy always produces clean visible text:
     - Replaces `MathsSpan` ranges (which hold `\uFFFC` object-replacement markers in `MathsSpansConverter`) with `span.tex`.
     - Strips `ExtraCharacterSpan` non-content characters (e.g. wysiwyg empty-block placeholders).
     - For `MentionSpan` / `CustomMentionSpan` ranges intersecting the selection: when the selection covers the span, uses `mentionSpan.displayText` if non-empty (falling back to the underlying characters for partial slices).
     - Preserves Unicode surrogate pairs, emojis, newlines, code-block indentation, and RTL characters verbatim.
4. **Recomposition stability & isolated `Spannable`:**
   - `EditorStyledText`'s default `AndroidView` `update` block unconditionally calls `setText(...)`, which wipes active selection handles on any recomposition.
   - `SelectableMessageTextView.setSelectableContent(content: CharSequence)` caches `lastAppliedSource` and skips `setText` when `lastAppliedSource === content` (reference-equal `remember`ed content).
   - When `content` genuinely changes (initial load or live edit), it wraps `content` in a fresh `SpannableStringBuilder(content)` before calling `setText(..., BufferType.SPANNABLE)` so Android `Selection` spans never mutate a `Spannable` owned by `TimelineItem`.
5. **Dismissal, Back handling, RTL, Accessibility, Stable Reading:**
   - **Dismissal:** Close button `✕` or system Back (`BackHandler(enabled = state.textSelectionTarget != null)`) closes the overlay before navigating out of the room/thread. The underlying timeline is unmounted/unmodified in layout, so `TimelineReadingPosition` and the composer draft are completely preserved.
   - **RTL:** Native `AppCompatTextView` handles LTR, RTL, and mixed bidi selection geometry, handles, and reading order automatically.
   - **Accessibility (TalkBack):** Overlay top bar announces `"Select text"`; Close and Copy all buttons have ≥48dp targets and clear labels; `SelectableMessageTextView` supports TalkBack character/word/line granularity natively.

---

## 4. Protected State and Side-Effect Boundaries

- **Live redaction / caption removal protection:** While `textSelectionTarget != null`, `MessagesPresenter` checks whether `timelineState.timelineItems` contains the target item (`uniqueId`):
  - If the live event is no longer selectable (`!liveEvent.content.canSelectText()`, e.g., it was redacted or its caption was removed), `MessagesPresenter` immediately clears `textSelectionTarget = null` so deleted content never remains on screen.
  - If the live event was edited to new selectable content (different `formattedBody` / `formattedCaption` / `plainText`), `textSelectionTarget` updates to the new content.
  - If the live event's content is unchanged (e.g., new messages arrive, typing indicators change, read receipts update), `textSelectionTarget` remains referentially identical so active selection handles are never interrupted.
- **Mutual exclusion with multi-message selection:** Entering timeline multi-message selection mode (`TimelineEvent.EnterSelectionMode`, e.g., Forward) clears `textSelectionTarget = null`.
- **PII & logging boundary:** Timber logs only lifecycle/event metadata (e.g. `Timber.v("Open text selection for event=${event.id}")`). Message bodies, captions, and selected/copied substrings are **never** logged.
- **Side-effect boundary:** Clipboard writes occur exclusively via `ClipboardHelper.copyPlainText` on explicit Copy / Copy all. No Matrix SDK calls, room mutations, or persisted preferences are introduced.

---

## 5. Real Entry Paths, State, and Lifecycle Transitions

### Entry paths
1. **Room timeline:** `MessagesNode` → `MessagesPresenter` / `MessagesView` → `TimelineView` → `MessageEventBubble` long-press (or TalkBack custom action) → `ActionListView` → tap `TimelineItemAction.SelectText` → `MessagesEvent.HandleAction(TimelineItemAction.SelectText, event)` → `MessagesState.textSelectionTarget != null` → `MessageTextSelectionOverlay`.
2. **Thread timeline:** `ThreadedMessagesNode` reuses `MessagesPresenter` and `MessagesView` directly → identical entry path works automatically in threads.

### State and lifecycle transitions

```text
[Timeline idle: textSelectionTarget = null]
   │
   ├─ Long-press eligible message → ActionList opens (contains SelectText)
   │     └─ Tap SelectText → ActionList clears, keyboard hidden,
   │        textSelectionTarget = MessageTextSelectionTarget(...)
   │        → [Overlay active]
   │
[Overlay active: textSelectionTarget != null]
   ├─ User selects partial range → native Copy → onCopySelection(substring)
   │     → ClipboardHelper.copyPlainText(substring) + Snackbar
   │     → selection clears, stays in [Overlay active]
   ├─ User taps "Copy all" → onCopySelection(fullVisibleText)
   │     → ClipboardHelper.copyPlainText(fullVisibleText) + Snackbar
   │     → stays in [Overlay active]
   ├─ Live timeline update (new unrelated message / typing / receipt)
   │     → target unchanged → stays in [Overlay active] with selection intact
   ├─ Live timeline edit on target event
   │     → target.content updated → view refreshes text
   ├─ Live timeline redaction or caption removal on target event
   │     → textSelectionTarget = null → [Timeline idle]
   ├─ Multi-message selection mode entered
   │     → textSelectionTarget = null → [Timeline idle]
   └─ Tap Close (✕) or System Back (BackHandler)
         → MessagesEvent.DismissTextSelection → textSelectionTarget = null
         → [Timeline idle] (timeline scroll position & composer draft unchanged)
```

---

## 6. Acceptance Criteria and Documentation

### Acceptance criteria

| ID | Criterion |
| :--- | :--- |
| **AC1** | **Eligibility & action ordering:** `TimelineItemAction.SelectText` appears in `ActionListView` (ordered immediately after `CopyText` / `CopyCaption`) for non-blank `TimelineItemTextContent`, `TimelineItemNoticeContent`, `TimelineItemEmoteContent`, and displayed non-blank captions on image, video, file, audio, gallery, and multi-attachment messages. It does **not** appear for redacted, UTD/encrypted, unknown, state, call/RTC, sticker, voice, poll, location, interactive UI, or uncaptioned media messages. |
| **AC2** | **Partial selection & copy (plain & formatted):** Opening `Select text` displays the message's rendered formatted content (plain text, bold/italic, headings, lists, blockquotes, inline code, code blocks, mentions, maths, and full continuous text for `AnswerNavigationView` messages) in a natively selectable `SelectableMessageTextView` (`isTextSelectable == true`). Selecting a partial range and tapping Copy copies **only** that partial visible substring to the clipboard (with `MathsSpan` `\uFFFC` converted to TeX, `MentionSpan` resolved to visible display text, `ExtraCharacterSpan` stripped, and no `<mx-reply>` fallback or raw Markdown/HTML leakage) and shows copy feedback. |
| **AC3** | **Captioned media & threads:** Opening `Select text` on a captioned image/video/file/audio/gallery/attachments message displays the visible formatted caption for partial selection; opening `Select text` inside a thread works identically to a room timeline. |
| **AC4** | **Link/mention selection inside overlay:** Inside the Select text overlay, tapping or long-pressing on a link or mention does **not** trigger navigation or open external URLs; it selects text like a general text field. |
| **AC5** | **Recomposition & live-update safety:** Unrelated recompositions / background timeline updates do **not** call `setText` again or clear an active selection, and selection spans never mutate `TimelineItem`'s underlying `CharSequence`. If the target message is redacted or its caption is removed while the overlay is open, the overlay dismisses automatically. |
| **AC6** | **Timeline non-regression:** Outside the overlay, long-press still opens `ActionListView`, tapping links/mentions still navigates, swipe-to-reply still works, and dismissing the overlay via Close or system Back preserves the timeline scroll position (`TimelineReadingPosition`) and composer draft without closing the room/thread. |
| **AC7** | **RTL, Accessibility & Previews:** RTL/bidi text selects cleanly; TalkBack exposes `"Select text"` via the message actions menu and clear labels (≥48dp targets) for Close and Copy all; `@PreviewsDayNight` previews with `PreviewParameterProvider` cover light/dark states of `MessageTextSelectionOverlay` (and any new `ActionListStatePreviewParam` state is appended at the end of the sequence so existing screenshot goldens/shards are preserved; no local screenshot recording). |
| **AC8** | **Privacy, logging & default-on:** Feature is enabled by default with no feature flag/Labs toggle. Timber logs only event/unique IDs; message text and selected substrings are never logged. Uses `tryOrNull` if any fallible helper is needed (never `runCatching`). |
| **AC9** | **Code size & quality gates:** Production additions stay ≤ 500 lines (`git diff --stat`), pass unit tests, `ktlintCheck`, `detekt`, `lintDebug`, Konsist tests, and `:app:assembleGplayDebug`. |

### Required documentation

| ID | Deliverable |
| :--- | :--- |
| **D1** | This approved plan at `docs/features/message-text-selection-plan.md` (with Approval record populated). |
| **D2** | New English strings added only to `temporary.xml` (never `localazy.xml`) following repo key conventions (`action_select_text`, `screen_room_text_selection_hint`). |

---

## 7. Implementing Surfaces and Task Breakdown

Because the change is cohesive and compact (~260–340 production LOC across one feature module plus two 1-line shared entries), it is planned as **one single coherent task `T1`** (no artificial split, no implementation fanout).

### Task `T1` — Partial text selection (Action Sheet entry, Select Text overlay, copy extraction, wiring, previews, and tests)

#### Files to add / edit

**New files (`features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/textselection/`):**
- `MessageTextSelectionTarget.kt` — `@Immutable data class MessageTextSelectionTarget` (`eventId`, `uniqueId`, `content: SelectableContent` with `TextMessage` and `Caption` variants) + `fun TimelineItem.Event.toTextSelectionTarget(): MessageTextSelectionTarget?` and `fun TimelineItemEventContent.canSelectText(): Boolean`.
- `SelectablePlainTextExtractor.kt` — pure helper `internal fun extractSelectablePlainText(source: CharSequence, start: Int, end: Int): String` handling `MathsSpan` (`\uFFFC` → `tex`), `MentionSpan` / `CustomMentionSpan` (`displayText`), and `ExtraCharacterSpan` stripping.
- `SelectableMessageTextView.kt` — `internal class SelectableMessageTextView(context: Context) : EditorStyledTextView(context)` with `isNativeCodeEnabled = false`, `setTextIsSelectable(true)`, cleared link listeners, reference-guarded `setSelectableContent(CharSequence)` using fresh `SpannableStringBuilder`, and `onTextContextMenuItem(android.R.id.copy)` routing through `extractSelectablePlainText` → `onCopySelection`.
- `MessageTextSelectionOverlay.kt` — Compose full-screen overlay (`Surface` + `Scaffold` + `TopAppBar` with Close & Copy all + hint + `HorizontalDivider` + `AndroidView` hosting `ScrollView` + `SelectableMessageTextView`, with `LocalInspectionMode || LocalUiTestMode` Compose `SelectionContainer` fallback, plus `@PreviewsDayNight` preview + `MessageTextSelectionTargetPreviewParam`).

**Modified production files:**
- `libraries/ui-strings/src/main/res/values/temporary.xml` — add `<string name="action_select_text">Select text</string>`.
- `features/messages/impl/src/main/res/values/temporary.xml` — add `<string name="screen_room_text_selection_hint">Touch and hold to select text</string>`.
- `libraries/testtags/src/main/kotlin/io/element/android/libraries/testtags/TestTags.kt` — add `messageTextSelectionOverlay`, `messageTextSelectionClose`, `messageTextSelectionCopyAll`, `messageTextSelectionText`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/actionlist/model/TimelineItemAction.kt` — add `SelectText(CommonStrings.action_select_text, CompoundDrawables.ic_compound_text_formatting)`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/actionlist/model/TimelineItemActionComparator.kt` — insert `TimelineItemAction.SelectText` immediately after `CopyText`, `CopyCaption`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/actionlist/ActionListPresenter.kt` — add `TimelineItemAction.SelectText` when `timelineItem.content.canSelectText()`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesState.kt` — add `val textSelectionTarget: MessageTextSelectionTarget? = null`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesEvent.kt` — add `data object DismissTextSelection : MessagesEvent` and `data class CopySelectedText(val text: String) : MessagesEvent`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesPresenter.kt` — hold `textSelectionTarget`, handle `TimelineItemAction.SelectText`, `MessagesEvent.DismissTextSelection`, `MessagesEvent.CopySelectedText` (copies via `clipboardHelper.copyPlainText` + snackbar without logging text), clear on `EnterSelectionMode`, and reconcile against `timelineState.timelineItems` (auto-dismiss on redaction/caption removal, refresh on edit, preserve identity when unchanged).
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesView.kt` — wrap root content in `Box`, add `BackHandler(enabled = state.textSelectionTarget != null)`, and render `MessageTextSelectionOverlay` when `state.textSelectionTarget != null`.
- `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/actionlist/ActionListStatePreviewParam.kt` — append one preview state at the **end** of the sequence showing `TimelineItemAction.SelectText` (do **not** alter existing `aTimelineItemActionList` or earlier sequence entries).

**Tests to add / update (`features/messages/impl/src/test/...`):**
- `textselection/SelectablePlainTextExtractorTest.kt` — partial slices, multiline/code blocks, links, `MathsSpan` (`\uFFFC` → `tex`), `MentionSpan` / `CustomMentionSpan` (`displayText`), `ExtraCharacterSpan` stripping, RTL/emoji/surrogate pairs, out-of-bounds/empty guard.
- `textselection/SelectableMessageTextViewTest.kt` (Robolectric) — verifies `isTextSelectable == true`, link listeners are null, `setSelectableContent` skips `setText` on same reference (preserving `selectionStart`/`selectionEnd`), isolates into fresh `Spannable` without mutating source, `onTextContextMenuItem(android.R.id.copy)` invokes `onCopySelection` with only the selected substring and clears selection.
- `textselection/MessageTextSelectionOverlayTest.kt` (Robolectric Compose UI) — verifies overlay renders text/caption, Close button & Back dismiss, Copy all invokes callback with full visible text.
- `actionlist/ActionListPresenterTest.kt` — update existing expected action lists for text/captioned items and add assertions for `SelectText` presence (text, notice, emote, captioned image/video/file/audio/gallery/attachments) and absence (redacted, UTD, uncaptioned media, sticker, voice, poll, location, state).
- `MessagesPresenterTest.kt` — verify `HandleAction(SelectText, event)` sets `textSelectionTarget`, `CopySelectedText` copies via `FakeClipboardHelper` + posts snackbar, `DismissTextSelection` clears target, live redaction/caption removal auto-dismisses target, unrelated timeline updates preserve target identity, and `Forward` / selection mode clears target.

---

## 8. Criterion → Test / Evidence Map

| Criterion | Unit / Robolectric Tests | Static / Build Checks | E2E Verification |
| :--- | :--- | :--- | :--- |
| **AC1** | `ActionListPresenterTest`, `TimelineItemActionComparatorTest` | — | E2E-1, E2E-4 |
| **AC2** | `SelectablePlainTextExtractorTest`, `SelectableMessageTextViewTest`, `MessagesPresenterTest` | — | E2E-1, E2E-2 |
| **AC3** | `ActionListPresenterTest`, `MessagesPresenterTest`, `MessageTextSelectionOverlayTest` | — | E2E-3 |
| **AC4** | `SelectableMessageTextViewTest` (null link listeners) | — | E2E-2 |
| **AC5** | `SelectableMessageTextViewTest` (recomposition preservation + isolated Spannable), `MessagesPresenterTest` (redaction dismiss + unrelated update stability) | — | E2E-1, E2E-4 |
| **AC6** | `MessageTextSelectionOverlayTest` (Back/Close), existing `TimelineStableReadingTest` & `MessagesViewTest` | — | E2E-5, E2E-6 |
| **AC7** | `SelectablePlainTextExtractorTest` (RTL), `MessageTextSelectionOverlayTest` (semantics/labels) | Previews compile (`assembleGplayDebug`); CI records screenshots | E2E-1, E2E-6 |
| **AC8** | `MessagesPresenterTest` (no flag gating; no text logging) | Code review + `detekt` | E2E-1 |
| **AC9** | All module unit tests | `ktlintCheck`, `detekt`, `lintDebug`, Konsist, `assembleGplayDebug`, `git diff --stat` | — |

---

## 9. Exact Verification Commands

All Gradle invocations must use `./tools/gradle-local.sh` (per root `AGENTS.md`, inside `nix develop --command` when needed):

```sh
# 1. Focused feature unit tests
./tools/gradle-local.sh :features:messages:impl:testDebugUnitTest \
  --tests "io.element.android.features.messages.impl.textselection.*" \
  --tests "io.element.android.features.messages.impl.actionlist.*" \
  --tests "io.element.android.features.messages.impl.MessagesPresenterTest" \
  --tests "io.element.android.features.messages.impl.MessagesViewTest"

# 2. Full messages module unit test regression (includes TimelineStableReadingTest)
./tools/gradle-local.sh :features:messages:impl:testDebugUnitTest

# 3. Style, static analysis, lint, architecture
./tools/gradle-local.sh ktlintCheck detekt
./tools/gradle-local.sh :features:messages:impl:lintDebug
./tools/gradle-local.sh :tests:konsist:testDebugUnitTest

# 4. Build debug APK for E2E
./tools/gradle-local.sh :app:assembleGplayDebug

# 5. Production size check (must be ≤ 500 additions)
git diff --stat refs/remotes/origin/develop -- '*/src/main/*'
```

Screenshot baselines are recorded by CI only (PR label `Record-Screenshots`); never record screenshots locally.

---

## 10. E2E Journey (Sandbox Emulator)

**Resource declaration:** Reuse the existing approved `android-sandbox` qex declaration in root `AGENTS.md` (4 CPU, 12 GiB RAM, 2h timeout). No new resource variant is needed. Build `:app:assembleGplayDebug` before starting the emulator and install the matching ABI APK (`app-gplay-x86_64-debug.apk` or `app-gplay-arm64-v8a-debug.apk`) using `adb install -r --no-incremental` / Orca `--reinstall` per `.agents/skills/element-x-android-e2e/SKILL.md`.

**Fixtures:** Dedicated test account and dedicated synthetic test room (preserve existing sessions; never clear app data or use personal rooms). Seed synthetic messages:
1. **M1 (Plain multi-word):** `"Alpha bravo charlie delta echo foxtrot"`
2. **M2 (Formatted HTML + link + code block, sent as a reply to M1 so `<mx-reply>` is present):** bold phrase `"important token"`, URL `"https://example.org/docs"`, and code block `"val answer = 42"`.
3. **M3 (Captioned image or file, or thread reply in a test thread):** caption `"Sunset over mountain ridge"` (or thread reply `"Thread alpha beta gamma"`).
4. **M4 (Redacted message):** send `"Temp message"` and redact/remove it.

### Critical capability probe (before running assertions)
- Open `Select text` on M1 and inspect `ORCA emulator ax --device <serial> --json`.
- Verify that the `SelectableMessageTextView` node exposes text and bounds, that long-pressing a word (e.g., `"charlie"` via `ORCA emulator long-press` or `adb shell input swipe x y x y 800`) activates native selection handles and exposes the Android floating toolbar (`Copy` / `Select all`) in the AX tree (or verify double-tap word selection + dragging the end handle across `"delta"`), and that tapping `Copy` populates the clipboard so pasting into the room composer inserts **only** the selected substring.
- If the emulator's floating `ActionMode` window is not directly clickable via AX node on that API level, probe tapping the `"Copy"` action via its live AX bounds or `adb shell input keyevent 278` (KEYCODE_COPY) only after first proving native touch selection placed a partial range — and record exact coordinates, AX trees, and screenshots under `build/e2e/message-text-selection/`. Never fake selection with `"Copy all"`.

### Journey windows and expected results

1. **E2E-1 — Plain message partial selection & copy:**
   - Long-press M1 → verify Action Sheet shows `"Select text"` next to `"Copy text"`.
   - Tap `"Select text"` → verify overlay opens with `"Select text"` header and M1's full text.
   - Long-press `"bravo"` (and drag end handle to include `"charlie"`, or select `"bravo"` as a strict partial substring) → tap native `"Copy"`.
   - Dismiss overlay via Close `✕`.
   - Focus the room composer, paste from clipboard (`KEYCODE_PASTE` or long-press Paste), and inspect AX tree.
   - **Assert:** Composer contains **only** the partial substring (e.g. `"bravo charlie"` or `"bravo"`), strictly shorter than M1 and not containing `"Alpha"` or `"foxtrot"`. Clear the composer draft afterwards.
2. **E2E-2 — Formatted HTML, link & reply (`<mx-reply>`):**
   - Long-press M2 → tap `"Select text"`.
   - Long-press on the link text (`"https://example.org/docs"`) or code block (`"answer"`) inside the overlay.
   - **Assert:** No browser/link confirmation dialog opens; text selects natively. Copy the partial selection, close overlay, paste into composer, and **assert** only the selected visible substring is pasted (no `<mx-reply>` quoted M1 text and no raw HTML/Markdown tags).
3. **E2E-3 — Thread message (and captioned media if seeded):**
   - Open a thread containing `"Thread alpha beta gamma"` → long-press → tap `"Select text"` → select `"beta"` → Copy → dismiss → paste into thread composer → **assert** only `"beta"` is pasted.
   - (If captioned media M3 is seeded in the room, long-press M3 → tap `"Select text"` → verify caption text opens and partial copy works.)
4. **E2E-4 — Excluded items:**
   - Long-press redacted message M4 → **assert** Action Sheet does **not** show `"Select text"`. Dismiss Action Sheet.
5. **E2E-5 — Timeline non-regression:**
   - Tap the link in M2 directly in the timeline → **assert** link click handling still triggers (link dialog or browser opens); dismiss it.
   - Swipe M1 horizontally to reply → **assert** reply bar appears in composer; cancel reply.
   - Scroll the timeline up/down → **assert** smooth scrolling and stable reading position remain intact.
6. **E2E-6 — Back dismissal & draft preservation:**
   - Type `"Keep draft "` in the composer without sending.
   - Long-press M1 → tap `"Select text"` → press system Back (`ORCA emulator button back`).
   - **Assert:** Overlay closes, user remains in the same room (not navigated back to room list), and composer still contains `"Keep draft "`.

### Evidence & cleanup
- Save pre/post AX trees, screenshots of the Action Sheet, active selection handles + floating toolbar, and composer paste assertions under git-ignored `build/e2e/message-text-selection/`.
- Clear the temporary composer draft, leave existing emulator sessions and account data intact, and stop/release any test-only processes cleanly.

---

## 11. Approval

- **Reviewed plan revision (sha256):** `4d3724521d42333392f3459fdcd925c19d43d1d3dbe3a2ef369e9a823125edb5`
- **UI prototype reviewed:** `https://artifacts.kazuki.m.mado.moe/a/0aae6ba2-0823-42c5-bf8c-e13ec3033dba?revision=1` (user selected `option A`)
- **Approval question:** `Do you approve docs/features/message-text-selection-plan.md (Option A, sha256: 4d3724521d42) for implementation?`
- **User decision:** `Approve plan` (recorded at `2026-11-20T23:31:03-08:00 PST`)
