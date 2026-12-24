package lgtm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import lgtm.core.Grader

internal const val CODE_TAG = "code"

internal fun lineTag(line: Int): String = "line_$line"

internal fun numberTag(line: Int): String = "number_$line"

internal fun IntRange?.tapped(line: Int): IntRange? {
    if (this == null) return line..line
    if (line in this) return if (first == last) null else line..line
    val wider = minOf(first, line)..maxOf(last, line)
    return if (wider.count() <= Grader.MAX_PICKED) wider else line..line
}

@Composable
internal fun CodeView(
    lines: List<String>,
    picked: IntRange?,
    answer: IntRange?,
    onTap: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    first: Int = 1,
    noted: Set<Int> = emptySet(),
    lineHeight: Dp = 48.dp,
) {
    val markOf = { line: Int -> if (line in noted) Mark.PICKED else markOf(line, picked, answer) }
    val style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            Column(Modifier.width(IntrinsicSize.Max)) {
                for (line in first until first + lines.size) LineNumber(line, markOf(line), style, lineHeight, onTap)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val width = maxWidth
                Column(
                    Modifier
                        .testTag(CODE_TAG)
                        .horizontalScroll(rememberScrollState())
                        .width(IntrinsicSize.Max)
                        .widthIn(min = width),
                ) {
                    lines.forEachIndexed { index, text ->
                        CodeLine(first + index, text, markOf(first + index), style, lineHeight, onTap)
                    }
                }
            }
        }
    }
}

private enum class Mark { NONE, PICKED, ANSWER }

private fun markOf(line: Int, picked: IntRange?, answer: IntRange?): Mark = when {
    answer != null && line in answer -> Mark.ANSWER
    picked != null && line in picked -> Mark.PICKED
    else -> Mark.NONE
}

private val Mark.background: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        Mark.NONE -> Color.Transparent
        Mark.PICKED -> MaterialTheme.colorScheme.tertiaryContainer
        Mark.ANSWER -> MaterialTheme.colorScheme.primaryContainer
    }

private fun Mark.textColor(plain: Color, picked: Color, answer: Color): Color = when (this) {
    Mark.NONE -> plain
    Mark.PICKED -> picked
    Mark.ANSWER -> answer
}

@Composable
private fun LineNumber(line: Int, mark: Mark, style: TextStyle, height: Dp, onTap: ((Int) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .background(if (mark == Mark.NONE) colors.surfaceContainerLow else mark.background)
            .testTag(numberTag(line))
            .clearAndSetSemantics {}
            .then(if (onTap == null) Modifier else Modifier.clickable { onTap(line) })
            .heightIn(min = height)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            "$line",
            color = mark.textColor(colors.onSurfaceVariant, colors.onTertiaryContainer, colors.onPrimaryContainer),
            fontWeight = if (mark == Mark.NONE) FontWeight.Normal else FontWeight.Bold,
            textAlign = TextAlign.End,
            maxLines = 1,
            style = style,
        )
    }
}

@Composable
private fun CodeLine(
    line: Int,
    text: String,
    mark: Mark,
    style: TextStyle,
    height: Dp,
    onTap: ((Int) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val isMarked = mark != Mark.NONE
    val label = if (text.isBlank()) {
        stringResource(R.string.line_empty, "$line")
    } else {
        stringResource(R.string.line_label, "$line", text.trim())
    }
    Box(
        Modifier
            .fillMaxWidth()
            .background(mark.background)
            .then(
                if (onTap == null) {
                    Modifier.semantics(mergeDescendants = true) { selected = isMarked }
                } else {
                    Modifier.selectable(isMarked) { onTap(line) }
                },
            )
            .testTag(lineTag(line))
            .semantics { contentDescription = label }
            .heightIn(min = height)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            Modifier.clearAndSetSemantics {},
            color = mark.textColor(colors.onSurface, colors.onTertiaryContainer, colors.onPrimaryContainer),
            softWrap = false,
            maxLines = 1,
            style = style,
        )
    }
}
