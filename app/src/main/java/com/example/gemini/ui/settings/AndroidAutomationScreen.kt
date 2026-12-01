package com.example.gemini.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.adb.AdbConnectManager
import com.example.gemini.data.automation.AndroidAutomation
import com.example.gemini.theme.QuotaGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android Automation has no on/off switch: it is "on" once the user grants the Accessibility service here,
 * and the android_automation_mcp server refuses to connect until then.
 */
@Composable
fun AndroidAutomationScreen(cardBg: Color, cardBorder: BorderStroke, onOpenAdbConnect: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AdbConnectManager.init(context); AdbConnectManager.refresh() }
    val adb by AdbConnectManager.state.collectAsState()

    var running by remember { mutableStateOf(AndroidAutomation.isServiceRunning()) }
    var enabledInSettings by remember { mutableStateOf(AndroidAutomation.isServiceEnabledInSettings(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            running = AndroidAutomation.isServiceRunning()
            enabledInSettings = AndroidAutomation.isServiceEnabledInSettings(context)
            delay(1000)
        }
    }
    var enablingViaAdb by remember { mutableStateOf(false) }
    var adbError by remember { mutableStateOf<String?>(null) }
    val adbDevice = adb.connectedDevice

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Status
        val (tint, title, subtitle) = when {
            running -> Triple(QuotaGreen, stringResource(R.string.androidauto_status_allowed), stringResource(R.string.androidauto_status_allowed_desc))
            enabledInSettings -> Triple(Amber, stringResource(R.string.androidauto_status_not_running), stringResource(R.string.androidauto_status_not_running_desc))
            else -> Triple(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), stringResource(R.string.androidauto_status_not_allowed), stringResource(R.string.androidauto_status_not_allowed_desc))
        }
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.TouchApp, null, tint = tint, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)) {
            Row(Modifier.padding(14.dp)) {
                Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.androidauto_warning),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
            }
        }

        // 1. Accessibility service (required)
        StepCard(1, stringResource(R.string.androidauto_step_accessibility), if (running) stringResource(R.string.androidauto_status_allowed) else stringResource(R.string.androidauto_status_required), cardBg, cardBorder, badgeColor = if (running) QuotaGreen else Amber) {
            Hint(stringResource(R.string.androidauto_hint_accessibility))
            CheckRow(stringResource(R.string.androidauto_checkrow_accessibility), running)
            if (!running) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { AndroidAutomation.openAccessibilitySettings(context) }) { Text(stringResource(R.string.androidauto_open_accessibility)) }
                    if (adbDevice != null) OutlinedButton(
                        enabled = !enablingViaAdb,
                        onClick = {
                            enablingViaAdb = true; adbError = null
                            scope.launch {
                                AndroidAutomation.enableViaAdb(context).onFailure { adbError = it.message }
                                enablingViaAdb = false
                            }
                        }
                    ) { Text(if (enablingViaAdb) stringResource(R.string.androidauto_turning_on) else stringResource(R.string.androidauto_turn_on_adb)) }
                }
                adbError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                Surface(shape = RoundedCornerShape(10.dp), color = Amber.copy(alpha = 0.1f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.androidauto_restricted_title), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.androidauto_restricted_desc),
                            fontSize = 12.sp
                        )
                        TextButton(contentPadding = PaddingValues(0.dp), onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }) { Text(stringResource(R.string.androidauto_open_app_info)) }
                    }
                }
            } else {
                OutlinedButton(onClick = { AndroidAutomation.openAccessibilitySettings(context) }) { Text(stringResource(R.string.androidauto_turn_off_accessibility)) }
            }
        }

        // 2. Screenshots come with the service on Android 11+
        val screenshots = AndroidAutomation.canTakeScreenshots()
        StepCard(2, stringResource(R.string.androidauto_step_screenshots), if (screenshots && running) stringResource(R.string.androidauto_status_allowed) else null, cardBg, cardBorder) {
            Hint(
                if (screenshots) stringResource(R.string.androidauto_hint_screenshots_included)
                else stringResource(R.string.androidauto_hint_screenshots_older)
            )
        }

        // 3. ADB (optional)
        StepCard(3, stringResource(R.string.androidauto_step_adb), if (adbDevice != null) stringResource(R.string.androidauto_status_connected) else stringResource(R.string.androidauto_status_optional), cardBg, cardBorder,
            badgeColor = if (adbDevice != null) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) {
            Hint(stringResource(R.string.androidauto_hint_adb))
            CheckRow(stringResource(R.string.androidauto_checkrow_adb), adbDevice != null)
            adbDevice?.let { Text(it.serial, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            if (adbDevice == null) OutlinedButton(onClick = onOpenAdbConnect) { Text(stringResource(R.string.androidauto_open_adb_connect)) }
        }

        // Next step
        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.androidauto_then_add_mcp), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Hint(stringResource(R.string.androidauto_hint_mcp))
                Text(AndroidAutomation.tools().let { t -> (0 until t.length()).joinToString(" · ") { t.getJSONObject(it).getString("name").removePrefix("android_") } },
                    fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
        }
    }
}
