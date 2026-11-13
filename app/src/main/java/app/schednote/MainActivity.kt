package app.schednote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {

    /** True when opened from the Quick Settings tile or the share sheet: close after saving. */
    private val quick = mutableStateOf(false)
    private val sharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            SchedNoteTheme {
                MainScreen(
                    quick = quick.value,
                    sharedText = sharedText.value,
                    onSharedConsumed = { sharedText.value = null },
                    onQuickSaved = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        quick.value = i.getBooleanExtra(EXTRA_QUICK, false)
        if (i.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) {
                sharedText.value = text
                quick.value = true
            }
        }
    }

    companion object {
        const val EXTRA_QUICK = "quick"
    }
}
