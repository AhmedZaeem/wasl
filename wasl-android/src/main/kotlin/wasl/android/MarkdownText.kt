package wasl.android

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import wasl.core.MarkdownBlock
import wasl.core.MarkdownSpan
import wasl.core.markdownOf

@Composable
public fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { markdownOf(text) }
    val label = stringResource(R.string.wasl_ai_said, blocks.joinToString("\n", transform = ::spoken))
    SelectionContainer {
        Column(
            modifier.widthIn(max = 640.dp).semantics(mergeDescendants = true) { contentDescription = label },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val type = MaterialTheme.typography
            for (block in blocks) {
                when (block) {
                    is MarkdownBlock.Code -> Code(block.text)
                    is MarkdownBlock.Heading -> Words(block.spans, type.titleMedium)
                    is MarkdownBlock.Paragraph -> Words(block.spans, type.bodyLarge)
                    is MarkdownBlock.Item -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(block.mark, style = type.bodyLarge)
                        Words(block.spans, type.bodyLarge, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun spoken(block: MarkdownBlock): String = when (block) {
    is MarkdownBlock.Code -> block.text
    is MarkdownBlock.Heading -> spoken(block.spans)
    is MarkdownBlock.Paragraph -> spoken(block.spans)
    is MarkdownBlock.Item -> "${block.mark} ${spoken(block.spans)}"
}

private fun spoken(spans: List<MarkdownSpan>): String = spans.joinToString("") { it.text }

@Composable
private fun Words(spans: List<MarkdownSpan>, style: TextStyle, modifier: Modifier = Modifier) {
    val back = MaterialTheme.colorScheme.surfaceContainerHigh
    val text: AnnotatedString = buildAnnotatedString {
        for (span in spans) {
            val look = SpanStyle(
                fontWeight = if (span.isBold) FontWeight.Bold else null,
                fontFamily = if (span.isCode) FontFamily.Monospace else null,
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
                fontFamily = FontFamily.Monospace,
                textDirection = TextDirection.Ltr,
            ),
        )
    }
}
