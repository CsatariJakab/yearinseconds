package fi.jakab.yearinseconds

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import fi.jakab.yearinseconds.reminder.Reminders
import fi.jakab.yearinseconds.ui.YearApp
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    /** A day to open, from tapping the reminder notification. */
    private val openDate = mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            YearApp(openDate = openDate.value, onOpenDateHandled = { openDate.value = null })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val raw = intent?.getStringExtra(Reminders.EXTRA_OPEN_DATE) ?: return
        openDate.value = runCatching { LocalDate.parse(raw) }.getOrNull()
    }
}
