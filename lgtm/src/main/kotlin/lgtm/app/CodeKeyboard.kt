package lgtm.app

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

internal const val CODE_INPUT_TYPE = InputType.TYPE_CLASS_TEXT or
    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

internal class CodeInput(private val request: PlatformTextInputMethodRequest) : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
        val connection = request.createInputConnection(outAttributes)
        outAttributes.inputType = CODE_INPUT_TYPE
        outAttributes.initialCapsMode = 0
        return NoCapitals(connection)
    }
}

private class NoCapitals(connection: InputConnection) : InputConnectionWrapper(connection, false) {
    override fun getCursorCapsMode(reqModes: Int): Int = 0
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CodeKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput({ request, next -> next.startInputMethod(CodeInput(request)) }, content)
}
