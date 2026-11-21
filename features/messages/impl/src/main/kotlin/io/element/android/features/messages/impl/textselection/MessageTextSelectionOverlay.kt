/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.textselection

import android.content.Context
import android.graphics.Typeface
import android.text.SpannedString
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.BlockAppDrawerGestures
import io.element.android.libraries.designsystem.utils.LocalUiTestMode
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.maths.api.containsMathsSpans
import io.element.android.libraries.maths.api.withMathsMaxWidth
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.textcomposer.ElementRichTextEditorStyle
import io.element.android.libraries.textcomposer.mentions.LocalMentionSpanUpdater
import io.element.android.libraries.textcomposer.mentions.limitMentionPillWidth
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.wysiwyg.compose.internal.applyStyleInCompose
import io.element.android.wysiwyg.view.StyleConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageTextSelectionOverlay(
    target: MessageTextSelectionTarget,
    snackbarHostState: SnackbarHostState,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BlockAppDrawerGestures()
    val titleText = stringResource(CommonStrings.action_select_text)
    val resolvedText = SpannedString.valueOf(LocalMentionSpanUpdater.current.rememberMentionSpans(target.content.formattedText))
    val overlayMod = modifier.fillMaxSize().semantics { paneTitle = titleText }.testTag(TestTags.messageTextSelectionOverlay)
    Surface(modifier = overlayMod, color = ElementTheme.colors.bgCanvasDefault) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                val closeMod = Modifier.size(48.dp).testTag(TestTags.messageTextSelectionClose)
                val copyMod = Modifier.size(48.dp).testTag(TestTags.messageTextSelectionCopyAll)
                val closeDesc = stringResource(CommonStrings.action_close)
                val copyDesc = stringResource(CommonStrings.action_copy)
                val copyAll = { onCopyText(extractSelectablePlainText(resolvedText, 0, resolvedText.length)) }
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onDismiss, modifier = closeMod) { Icon(CompoundIcons.Close(), closeDesc) } },
                    title = { Text(text = titleText) },
                    actions = { IconButton(onClick = copyAll, modifier = copyMod) { Icon(CompoundIcons.Copy(), copyDesc) } },
                )
            },
        ) { paddingValues ->
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                val hintMod = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
                val hintText = stringResource(R.string.screen_room_text_selection_hint)
                Text(text = hintText, modifier = hintMod, color = ElementTheme.colors.textSecondary, style = ElementTheme.typography.fontBodySmRegular)
                HorizontalDivider()
                if (LocalInspectionMode.current || LocalUiTestMode.current) {
                    val m = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)
                    val s = ElementTheme.typography.fontBodyLgRegular
                    val tm = m.testTag(TestTags.messageTextSelectionText)
                    SelectionContainer { Text(text = target.content.plainText, modifier = tm, color = ElementTheme.colors.textPrimary, style = s) }
                } else {
                    val primary = ElementTheme.colors.textPrimary
                    CompositionLocalProvider(LocalContentColor provides primary, LocalTextStyle provides ElementTheme.typography.fontBodyLgRegular) {
                        val density = LocalDensity.current
                        val resolver = LocalFontFamilyResolver.current
                        val editorStyle = ElementRichTextEditorStyle.textStyle()
                        val styleConfig = remember(editorStyle, density) { editorStyle.toPublicStyleConfig(density) }
                        val t = editorStyle.text
                        val w = t.fontWeight ?: FontWeight.Normal
                        val s = t.fontStyle ?: FontStyle.Normal
                        val tf = remember(resolver, t) { resolver.resolve(t.fontFamily, w, s, t.fontSynthesis ?: FontSynthesis.All).value as? Typeface }
                        val hPadPx = with(density) { 24.dp.roundToPx() }
                        val vPadPx = with(density) { 16.dp.roundToPx() }
                        BoxWithConstraints(modifier = Modifier.fillMaxSize().limitMentionPillWidth(resolvedText)) {
                            val maxW = (constraints.maxWidth - hPadPx * 2).coerceAtLeast(0)
                            val displayText = remember(resolvedText, maxW) {
                                if (resolvedText.containsMathsSpans()) resolvedText.withMathsMaxWidth(maxW) else resolvedText
                            }
                            AndroidView(
                                modifier = Modifier.fillMaxSize().testTag(TestTags.messageTextSelectionText),
                                factory = { ctx -> createSelectableMessageScrollView(ctx, styleConfig) },
                                update = { sv ->
                                    val tv = sv.getChildAt(0) as SelectableMessageTextView
                                    tv.onCopySelection = onCopyText
                                    tv.setPadding(hPadPx, vPadPx, hPadPx, vPadPx)
                                    tv.applyStyleInCompose(editorStyle)
                                    tv.typeface = tf
                                    tv.updateStyle(styleConfig, DEFAULT_MENTION_DISPLAY_HANDLER)
                                    tv.setSelectableContent(displayText)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun createSelectableMessageScrollView(context: Context, initialStyle: StyleConfig): ScrollView = ScrollView(context).apply {
    isFillViewport = true
    clipToPadding = false
    addView(SelectableMessageTextView(context, initialStyle), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
}

internal class MessageTextSelectionTargetPreviewParam : PreviewParameterProvider<MessageTextSelectionTarget> {
    override val values = sequenceOf(
        MessageTextSelectionTarget(EventId("\$textEvent"), UniqueId("text"), SelectableContent.TextMessage("Alpha bravo charlie.", "Alpha bravo charlie.")),
        MessageTextSelectionTarget(EventId("\$captionEvent"), UniqueId("caption"), SelectableContent.Caption("Sunset over ridge", "Sunset over ridge")),
    )
}

@PreviewsDayNight
@Composable
internal fun MessageTextSelectionOverlayPreview(@PreviewParameter(MessageTextSelectionTargetPreviewParam::class) target: MessageTextSelectionTarget) =
    ElementPreview { MessageTextSelectionOverlay(target = target, snackbarHostState = SnackbarHostState(), onCopyText = {}, onDismiss = {}) }
