package lgtm.app

import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CodeKeyboardTest {
    @Test
    fun `the keyboard is told not to change code`() {
        val view = View(ApplicationProvider.getApplicationContext())
        val editor = EditorInfo()

        val connection = CodeInput { attributes ->
            attributes.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            attributes.initialCapsMode = TextUtils.CAP_MODE_SENTENCES
            BaseInputConnection(view, true)
        }.createInputConnection(editor)

        assertEquals(CODE_INPUT_TYPE, editor.inputType)
        assertEquals(0, editor.initialCapsMode)
        assertEquals(0, connection.getCursorCapsMode(TextUtils.CAP_MODE_SENTENCES))
    }
}
