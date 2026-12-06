package com.example.gemini.ui.settings

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.preferences.LocaleManager

/**
 * Per-app language. The choice is stored by [LocaleManager] and applied by every activity's
 * attachBaseContext, so nothing here depends on AppCompat's locale API (our activities are not
 * AppCompatActivity). A restart is needed because the current activity's resources were already
 * resolved.
 */
@Composable
fun LanguageSelectionScreen(
    cardBg: Color,
    cardBorder: BorderStroke
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(LocaleManager.current(context)) }
    var restartNeeded by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(R.string.settings_language_app_lang),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            stringResource(R.string.settings_language_change_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )

        LanguageRow(
            title = stringResource(R.string.settings_language_system),
            selected = current.isBlank(),
            cardBg = cardBg,
            cardBorder = cardBorder
        ) {
            if (current.isNotBlank()) {
                LocaleManager.set(context, "")
                current = ""
                restartNeeded = true
            }
        }
        LanguageRow(
            title = stringResource(R.string.settings_language_english),
            selected = current == "en",
            cardBg = cardBg,
            cardBorder = cardBorder
        ) {
            if (current != "en") {
                LocaleManager.set(context, "en")
                current = "en"
                restartNeeded = true
            }
        }
        LanguageRow(
            title = stringResource(R.string.settings_language_romanian),
            selected = current == "ro",
            cardBg = cardBg,
            cardBorder = cardBorder
        ) {
            if (current != "ro") {
                LocaleManager.set(context, "ro")
                current = "ro"
                restartNeeded = true
            }
        }
    }

    if (restartNeeded) {
        AlertDialog(
            onDismissRequest = { restartNeeded = false },
            title = { Text(stringResource(R.string.settings_language_restart_title)) },
            text = { Text(stringResource(R.string.settings_language_restart_body)) },
            confirmButton = {
                TextButton(onClick = {
                    restartNeeded = false
                    (context as? Activity)?.recreate()
                }) { Text(stringResource(R.string.settings_language_restart_now)) }
            },
            dismissButton = {
                TextButton(onClick = { restartNeeded = false }) {
                    Text(stringResource(R.string.settings_language_restart_later))
                }
            }
        )
    }
}

@Composable
private fun LanguageRow(
    title: String,
    selected: Boolean,
    cardBg: Color,
    cardBorder: BorderStroke,
    onSelect: () -> Unit
) {
    val stroke = if (selected) BorderStroke(cardBorder.width, MaterialTheme.colorScheme.primary) else cardBorder
    Row(
        Modifier
            .fillMaxWidth()
            .background(cardBg, RoundedCornerShape(12.dp))
            .border(stroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (selected) {
            Text("✓", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Suppress("unused")
private fun readLanguage(context: Context): String = LocaleManager.current(context)
