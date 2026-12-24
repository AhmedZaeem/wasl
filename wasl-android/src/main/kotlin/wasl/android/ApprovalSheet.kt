package wasl.android

import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import wasl.core.CardRow
import wasl.core.OpenCard

internal const val APPROVE_TAG = "wasl_approve"
internal const val HOLD_MS = 1_500
internal const val HOLD_FILL_ALPHA = 0.25f
private const val ARM_MS = 500L
private const val PAGE = 0.8f

@Composable
public fun ApprovalSheet(card: OpenCard?, onAnswer: (OpenCard, Boolean) -> Unit, bottomCover: Dp = 0.dp) {
    if (card != null) key(card) { Sheet(card, bottomCover, onAnswer) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(card: OpenCard, bottomCover: Dp, onAnswer: (OpenCard, Boolean) -> Unit) {
    val latest by rememberUpdatedState(onAnswer)
    var isAnswered by remember { mutableStateOf(false) }
    var isArmed by remember { mutableStateOf(false) }
    val answer = { approved: Boolean ->
        if (!isAnswered) {
            isAnswered = true
            latest(card, approved)
        }
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var isAllShown by remember { mutableStateOf(false) }
    val isMeasured by remember { derivedStateOf { scroll.maxValue != Int.MAX_VALUE } }
    LaunchedEffect(scroll) {
        snapshotFlow { isMeasured && scroll.viewportSize > 0 && !scroll.canScrollForward }.first { it }
        isAllShown = true
        delay(ARM_MS)
        isArmed = true
    }
    val activity = LocalActivity.current
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations != true) answer(false) }
    }
    ModalBottomSheet(
        onDismissRequest = { answer(false) },
        modifier = Modifier.padding(bottom = bottomCover),
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        DropObscuredTouches()
        Column(
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    card.card.title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.byContent(),
                )
                card.card.rows.forEach { Change(it) }
            }
            if (card.card.irreversible) {
                Text(stringResource(R.string.wasl_irreversible), color = MaterialTheme.colorScheme.error)
            }
            if (isMeasured && !isAllShown) {
                Button(
                    onClick = { scope.launch { scroll.animateScrollBy(scroll.viewportSize * PAGE) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = !isAnswered,
                ) { Text(stringResource(R.string.wasl_show_rest)) }
            } else if (card.card.irreversible) {
                HoldButton(isArmed && !isAnswered) { answer(true) }
            } else {
                Button(
                    onClick = { answer(true) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(APPROVE_TAG),
                    enabled = isArmed && !isAnswered,
                ) { Text(stringResource(R.string.wasl_approve)) }
            }
            OutlinedButton(
                onClick = { answer(false) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.wasl_decline)) }
        }
    }
}

@Composable
private fun DropObscuredTouches() {
    val root = LocalView.current.parent as? View ?: return
    DisposableEffect(root) {
        val before = root.filterTouchesWhenObscured
        root.filterTouchesWhenObscured = true
        onDispose { root.filterTouchesWhenObscured = before }
    }
}

@Composable
private fun Change(row: CardRow) {
    val before = row.before
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(row.label, style = MaterialTheme.typography.labelLarge.byContent())
        if (before != null) {
            Caption(R.string.wasl_before)
            Text(before, style = MaterialTheme.typography.bodyLarge.byContent())
            Caption(R.string.wasl_after)
        }
        Text(row.after, style = MaterialTheme.typography.bodyLarge.byContent())
    }
}

@Composable
private fun Caption(id: Int) {
    Text(
        stringResource(id),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun HoldButton(isEnabled: Boolean, onHeld: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val direction = LocalLayoutDirection.current
    val colors = MaterialTheme.colorScheme
    val approve = stringResource(R.string.wasl_approve)
    val held by rememberUpdatedState(onHeld)
    var progress by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(colors.errorContainer)
            .drawBehind {
                val width = size.width * progress
                val start = if (direction == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(colors.error.copy(alpha = HOLD_FILL_ALPHA), Offset(start, 0f), Size(width, size.height))
                drawRect(colors.error, Offset(start, size.height - HOLD_LINE.toPx()), Size(width, HOLD_LINE.toPx()))
            }
            .testTag(APPROVE_TAG)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                if (isEnabled) {
                    customActions = listOf(
                        CustomAccessibilityAction(approve) {
                            held()
                            true
                        },
                    )
                } else {
                    disabled()
                }
            }
            .pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                detectTapGestures(onPress = {
                    val holding = scope.launch {
                        val start = withFrameMillis { it }
                        while (progress < 1f) {
                            progress = ((withFrameMillis { it } - start) / HOLD_MS.toFloat()).coerceAtMost(1f)
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        held()
                    }
                    try {
                        tryAwaitRelease()
                    } finally {
                        holding.cancel()
                        progress = 0f
                    }
                })
            }
            .padding(HOLD_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.wasl_hold_to_approve),
            color = colors.onErrorContainer,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

private val HOLD_LINE = 4.dp
private val HOLD_PADDING = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

internal fun TextStyle.byContent(): TextStyle = copy(textDirection = TextDirection.Content)
