package lgtm.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lgtm.core.Progress
import lgtm.core.Snippet

internal const val CODE_SCREEN_TAG = "my_code"
internal const val CODE_FIELD_TAG = "code_field"

@Composable
internal fun CodeScreen(model: LgtmViewModel, progress: Progress) {
    val code = model.codeDraft
    val isTooLong = code.isNotBlank() && !Snippet.fits(code)
    Page(CODE_SCREEN_TAG) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Quiet(stringResource(R.string.code_text))
            CodeKeyboard {
                OutlinedTextField(
                    code,
                    model::writeCode,
                    Modifier.fillMaxWidth().testTag(CODE_FIELD_TAG),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = CodeFont,
                        textDirection = TextDirection.Ltr,
                    ),
                    label = { Text(stringResource(R.string.code_label)) },
                    supportingText = {
                        Text(
                            if (isTooLong) {
                                stringResource(R.string.code_too_long, "${Snippet.MAX_LINES}", "${Snippet.MAX_LENGTH}")
                            } else {
                                stringResource(R.string.code_secrets)
                            },
                        )
                    },
                    isError = isTooLong,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    minLines = 5,
                    maxLines = 12,
                )
            }
            Button(
                model::addSnippet,
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = Snippet.fits(code),
            ) {
                Text(stringResource(R.string.code_add))
            }
        }
        if (progress.snippets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading(stringResource(R.string.reviewed_code))
                Snippets(progress.snippets, model::openSnippet)
            }
        }
    }
}

@Composable
private fun Snippets(snippets: List<Snippet>, onOpen: (String) -> Unit) {
    Column {
        snippets.forEachIndexed { index, snippet ->
            if (index > 0) HorizontalDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(snippet.id) }
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        snippet.title,
                        fontFamily = CodeFont,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    )
                    Quiet(shortDate(snippet.addedOn))
                }
                Text(stringResource(verdictText(snippet)), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

internal fun verdictText(snippet: Snippet): Int = when (snippet.verdict?.isGood) {
    null -> R.string.not_reviewed
    true -> R.string.looks_good
    false -> R.string.needs_changes
}
