package com.example.gemini.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.attention.AgentNotifier

/**
 * Settings → Agents → Chat notifications. The ported [AgentNotifier] already persists each toggle in its
 * "chat_alerts" SharedPreferences and exposes a state flow + setter per setting; this screen just binds the UI
 * to that state (no new notification system). Keys are read by AgentNotifier.start() so the values apply even
 * before the app's first visit to this screen.
 */
@Composable
fun ChatNotificationsScreen(modifier: Modifier = Modifier) {
    val on by AgentNotifier.notificationsOn.collectAsState()
    val needsYou by AgentNotifier.notifyNeedsYou.collectAsState()
    val finished by AgentNotifier.notifyFinished.collectAsState()
    val banner by AgentNotifier.inAppBanner.collectAsState()
    val vibrate by AgentNotifier.vibrateNeedsYou.collectAsState()

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            stringResource(R.string.notif_intro),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        ToggleRow(stringResource(R.string.notif_master), on) { AgentNotifier.setNotificationsOn(it) }
        Spacer(Modifier.height(10.dp))
        ToggleRow(stringResource(R.string.notif_needs_you), needsYou) { AgentNotifier.setNotifyNeedsYou(it) }
        Spacer(Modifier.height(10.dp))
        ToggleRow(stringResource(R.string.notif_finished), finished) { AgentNotifier.setNotifyFinished(it) }
        Spacer(Modifier.height(10.dp))
        ToggleRow(stringResource(R.string.notif_in_app_banner), banner) { AgentNotifier.setInAppBanner(it) }
        Spacer(Modifier.height(10.dp))
        ToggleRow(stringResource(R.string.notif_vibrate), vibrate) { AgentNotifier.setVibrateNeedsYou(it) }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

/** The Agents page's row that opens [ChatNotificationsScreen]. */
@Composable
fun ChatNotificationsEntryRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val on by AgentNotifier.notificationsOn.collectAsState()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Notifications, null, tint = MaterialTheme.colorScheme.tertiary) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.notif_title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(if (on) R.string.gctx_on else R.string.gctx_off),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
