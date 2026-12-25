package lgtm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import lgtm.core.Block
import lgtm.core.Span
import lgtm.core.blocksOf
import lgtm.core.spansOf
import wasl.android.R as WaslR

@Composable
internal fun AnswerText(text: String) {
    val label = stringResource(WaslR.string.wasl_ai_said, text)
    val blocks = remember(text) { blocksOf(text) }
    SelectionContainer {
        Column(
            Modifier.widthIn(max = 640.dp).semantics(mergeDescendants = true) { contentDescription = label },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val type = MaterialTheme.typography
            for (block in blocks) {
                when (block) {
                    is Block.Code -> Code(block.text)
                    is Block.Heading -> Words(block.spans, type.titleMedium)
                    is Block.Paragraph -> Words(block.spans, type.bodyLarge)
                    is Block.Item -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(block.mark, style = type.bodyLarge)
                        Words(block.spans, type.bodyLarge, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Words(text: String, style: TextStyle) {
    Words(remember(text) { spansOf(text) }, style)
}

@Composable
private fun Words(spans: List<Span>, style: TextStyle, modifier: Modifier = Modifier) {
    val back = MaterialTheme.colorScheme.surfaceContainerHigh
    val text: AnnotatedString = buildAnnotatedString {
        for (span in spans) {
            val look = SpanStyle(
                fontWeight = if (span.isBold) FontWeight.Bold else null,
                fontFamily = if (span.isCode) CodeFont else null,
                background = if (span.isCode) back else SpanStyle().background,
            )
            withStyle(look) { append(span.text) }
        }
    }
    Text(text, modifier, style = style.copy(textDirection = TextDirection.Content))
}

@Composable
private fun Code(text: String) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text,
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
            softWrap = false,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = CodeFont,
                textDirection = TextDirection.Ltr,
            ),
        )
    }
}
