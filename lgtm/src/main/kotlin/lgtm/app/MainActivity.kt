package lgtm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import lgtm.core.Language
import lgtm.core.ProgressFile

internal class MainActivity : ComponentActivity() {
    private val model by viewModels<LgtmViewModel> {
        viewModelFactory {
            initializer {
                LgtmViewModel(createSavedStateHandle(), ProgressFile(File(filesDir, "progress.json")))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LgtmApp(model) }
    }

    override fun onStart() {
        super.onStart()
        val code = getString(R.string.language_code)
        model.refresh(Language.entries.first { it.code == code })
    }
}
