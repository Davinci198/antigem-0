package com.example.gemini.ui.orch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.gemini.theme.GeminiTheme

/**
 * The Tasks board on its own screen, so a notification can land where it says it will.
 *
 * The review notification used to open MainActivity, which drops the user on whatever was last open -
 * in practice, the chat list - while the notification said a task was waiting for a verdict. Opening
 * the board from a tiny activity keeps that promise without threading a "please open settings,
 * section Utilitare, then Sarcini" instruction through the chat screen's parameters.
 */
class OrchTasksActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        com.example.gemini.theme.AppFontScale.applyTo(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GeminiTheme {
                OrchTasksScreen(onClose = { finish() })
            }
        }
    }
}
