package com.example.gemini.ui.settings

import com.example.gemini.R
import com.example.gemini.theme.ChatWallpaper
import com.example.gemini.theme.ClaudeTerracotta
import com.example.gemini.theme.chatWallpaper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ChatWallpaperCard(cardBg: Color) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode = ChatWallpaper.mode
    // stringResource is a composable call; resolve it before the launcher lambda.
    val couldNotOpen = stringResource(R.string.wallpaper_could_not_open)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (!ChatWallpaper.setPicture(context, uri)) {
                android.widget.Toast.makeText(context, couldNotOpen, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun choosePicture() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cardBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.wallpaper_title), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.wallpaper_hint), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable
                fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) ClaudeTerracotta.copy(alpha = 0.14f) else Color.Transparent)
                            .border(1.dp, if (selected) ClaudeTerracotta.copy(alpha = 0.45f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Choice(stringResource(R.string.wallpaper_mode_theme), mode == ChatWallpaper.Mode.THEME) { ChatWallpaper.select(ChatWallpaper.Mode.THEME) }
                Choice(stringResource(R.string.wallpaper_mode_none), mode == ChatWallpaper.Mode.NONE) { ChatWallpaper.select(ChatWallpaper.Mode.NONE) }
                Choice(stringResource(R.string.wallpaper_mode_picture), mode == ChatWallpaper.Mode.PICTURE) {
                    if (ChatWallpaper.pictureReady) ChatWallpaper.select(ChatWallpaper.Mode.PICTURE) else choosePicture()
                }
            }

            if (mode == ChatWallpaper.Mode.PICTURE) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 64.dp, height = 104.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .chatWallpaper()
                            .clickable(onClickLabel = stringResource(R.string.wallpaper_change_picture)) { choosePicture() }
                    ) {
                        Column(Modifier.align(Alignment.Center).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(3) { i ->
                                Box(
                                    Modifier
                                        .height(4.dp)
                                        .width(if (i == 2) 26.dp else 44.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f))
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    OutlinedButton(onClick = { choosePicture() }, shape = RoundedCornerShape(10.dp)) {
                        Text(stringResource(R.string.wallpaper_change_picture), fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { ChatWallpaper.select(ChatWallpaper.Mode.NONE) }, shape = RoundedCornerShape(10.dp)) {
                        Text(stringResource(R.string.wallpaper_remove), fontSize = 13.sp)
                    }
                }

                val bg = MaterialTheme.colorScheme.background
                val text = MaterialTheme.colorScheme.onBackground
                val least = ChatWallpaper.minFade(bg, text)
                val shown = max(ChatWallpaper.fade, least)
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.wallpaper_fade_value, (shown * 100).roundToInt()),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface
                )
                Slider(
                    value = ChatWallpaper.fade,
                    onValueChange = { ChatWallpaper.changeFade(it) },
                    valueRange = 0f..0.95f,
                    colors = SliderDefaults.colors(thumbColor = ClaudeTerracotta, activeTrackColor = ClaudeTerracotta)
                )
                if (least > ChatWallpaper.fade) {
                    Text(
                        stringResource(R.string.wallpaper_fade_at_least, (least * 100).roundToInt()),
                        fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Switch) { ChatWallpaper.changeSoften(!ChatWallpaper.soften) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.wallpaper_soften), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(stringResource(R.string.wallpaper_soften_hint), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                    Switch(
                        checked = ChatWallpaper.soften,
                        onCheckedChange = { ChatWallpaper.changeSoften(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ClaudeTerracotta)
                    )
                }
            }
        }
    }
}