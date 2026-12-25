package lgtm.app

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

internal const val CODE_INPUT_TYPE = InputType.TYPE_CLASS_TEXT or
    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

internal class CodeInput(private val request: PlatformTextInputMethodRequest) : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
        request.createInputConnection(outAttributes).also { outAttributes.inputType = CODE_INPUT_TYPE }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CodeKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput({ request, next -> next.startInputMethod(CodeInput(request)) }, content)
}
