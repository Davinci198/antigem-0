package com.example.gemini.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.theme.ColorPicker
import com.example.gemini.theme.ColorPreset
import com.example.gemini.theme.CustomPalette
import com.example.gemini.theme.artWallpaperPreview
import com.example.gemini.ui.settings.ChatWallpaperCard
import com.example.gemini.theme.ThemePrefs
import com.example.gemini.theme.ThemeToken
import com.example.gemini.theme.bestForeground
import com.example.gemini.theme.contrastRatio
import com.example.gemini.theme.customPalette
import com.example.gemini.theme.darkPresets
import com.example.gemini.theme.defaultPreset
import com.example.gemini.theme.lightPresets
import com.example.gemini.theme.isAppInDarkTheme
import com.example.gemini.theme.mix
import androidx.compose.foundation.BorderStroke

/**
 * The theme editor: pick one shipped theme per side (dark / light), then bend each side.
 *
 * Three colours (accent, background, second accent) per side are enough for the whole app because
 * `theme/CustomPalette.kt` derives every surface, border and container from them; the tokens below
 * are the escape hatch for the few things a palette cannot guess, and each one is stored per side
 * so changing the dark theme never touches the light one.
 */
@Composable
fun ThemeColorsScreen() {
    ThemePrefs.version.value
    // LocalIsDarkTheme is a composition local: read it here, not inside remember{}.
    val darkNow = isAppInDarkTheme()
    var enabled by remember { mutableStateOf(ThemePrefs.enabled) }
    var side by remember { mutableStateOf(if (darkNow) ThemePrefs.SIDE_DARK else ThemePrefs.SIDE_LIGHT) }
    var accent by remember(side) { mutableStateOf(ThemePrefs.accentFor(side)) }
    var background by remember(side) { mutableStateOf(ThemePrefs.backgroundFor(side)) }
    var second by remember(side) { mutableStateOf(ThemePrefs.secondFor(side)) }
    var tokens by remember(side) { mutableStateOf(ThemePrefs.tokensFor(side)) }
    var openToken by remember { mutableStateOf<String?>(null) }

    fun reload() {
        enabled = ThemePrefs.enabled
        accent = ThemePrefs.accentFor(side)
        background = ThemePrefs.backgroundFor(side)
        second = ThemePrefs.secondFor(side)
        tokens = ThemePrefs.tokensFor(side)
    }

    val preview = ThemePrefs.previewPalette(accent, background, second, tokens)

    fun apply(next: Map<String, Color> = tokens) {
        enabled = true
        tokens = next
        ThemePrefs.setThemeForSide(side, accent, background, second, next)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_use_my_colours), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.theme_intro),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    if (on) apply() else ThemePrefs.reset()
                    reload()
                }
            )
        }

        GalleryHeader(
            title = stringResource(R.string.appearance_gallery_dark_title),
            hint = stringResource(R.string.appearance_gallery_dark_desc)
        )
        PresetRow(
            title = stringResource(R.string.theme_themes_dark),
            presets = darkPresets,
            accent = ThemePrefs.accentFor(ThemePrefs.SIDE_DARK),
            background = ThemePrefs.backgroundFor(ThemePrefs.SIDE_DARK),
            onPick = { preset ->
                accent = preset.accent
                ThemePrefs.applyPreset(preset)
                reload()
            }
        )

        GalleryHeader(
            title = stringResource(R.string.appearance_gallery_light_title),
            hint = stringResource(R.string.appearance_gallery_light_desc)
        )
        PresetRow(
            title = stringResource(R.string.theme_themes_light),
            presets = lightPresets,
            accent = ThemePrefs.accentFor(ThemePrefs.SIDE_LIGHT),
            background = ThemePrefs.backgroundFor(ThemePrefs.SIDE_LIGHT),
            onPick = { preset ->
                ThemePrefs.applyPreset(preset)
                reload()
            }
        )

        // CustomPalette stores one colour set per side and no named custom themes,
        // so there is nothing to delete — this only says so instead of inventing storage.
        Text(
            stringResource(R.string.appearance_gallery_custom_note),
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )

        Text(stringResource(R.string.appearance_edit_side_title), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                ThemePrefs.SIDE_DARK to stringResource(R.string.appearance_side_dark),
                ThemePrefs.SIDE_LIGHT to stringResource(R.string.appearance_side_light)
            ).forEach { (value, label) ->
                val isSel = side == value
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { side = value },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isSel) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    )
                ) {
                    Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        ColorPicker(label = stringResource(R.string.theme_accent), color = accent, onColorChange = { accent = it; apply() })
        ColorPicker(label = stringResource(R.string.theme_background), color = background, onColorChange = { background = it; apply() })

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_second_colour), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.theme_second_colour_hint),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = second == null,
                onCheckedChange = { match ->
                    second = if (match) null else background.mix(accent, 0.35f)
                    apply()
                }
            )
        }
        if (second != null) {
            ColorPicker(label = stringResource(R.string.theme_second_colour), color = second ?: accent, onColorChange = { second = it; apply() })
        }

        Text(stringResource(R.string.theme_fine_tuning), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.theme_fine_tuning_hint),
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )

        listOf(
            ThemeToken.SURFACE,
            ThemeToken.SURFACE_VARIANT,
            ThemeToken.OUTLINE,
            ThemeToken.MUTED,
            ThemeToken.CODE_BG
        ).forEach { key ->
            val current = tokens[key]
            val shown = current ?: resolved(preview, key)
            TokenRow(
                key = key,
                colour = shown,
                overridden = current != null,
                expanded = openToken == key,
                onToggle = { openToken = if (openToken == key) null else key },
                onPick = { picked -> apply(tokens + (key to picked)) },
                onClear = { apply(tokens - key) }
            )
        }

        ChatWallpaperCard(cardBg = MaterialTheme.colorScheme.surfaceVariant)

        ContrastNotes(preview)

        Text(stringResource(R.string.theme_preview), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(preview.background, RoundedCornerShape(14.dp))
                .border(1.dp, preview.outline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.setui_theme_sample_title), color = preview.darkColors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(
                    R.string.theme_contrast_body,
                    "%.1f".format(contrastRatio(preview.darkColors.onSurface, preview.background)),
                    "%.1f".format(contrastRatio(preview.accent.bestForeground(), preview.accent))
                ),
                color = preview.muted,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .background(preview.accent, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(stringResource(R.string.theme_send), color = preview.accent.bestForeground(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .background(preview.surfaceVariant, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(stringResource(R.string.theme_stop), color = preview.darkColors.onSurfaceVariant, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(preview.codeBg, RoundedCornerShape(6.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.horizontalGradient(listOf(preview.accent, preview.accentSoft)),
                        RoundedCornerShape(10.dp)
                    )
            )
        }

        OutlinedButton(
            onClick = {
                enabled = false
                ThemePrefs.reset()
                reload()
            }
        ) { Text(stringResource(R.string.theme_back_to_palette)) }

        Spacer(Modifier.height(8.dp))
    }
}

/** The colour a token would have without an override, so the editor can show it next to the swatch. */
private fun resolved(palette: CustomPalette, key: String): Color = when (key) {
    ThemeToken.SURFACE -> palette.surface
    ThemeToken.SURFACE_VARIANT -> palette.surfaceVariant
    ThemeToken.OUTLINE -> palette.outline
    ThemeToken.MUTED -> palette.muted
    ThemeToken.CODE_BG -> palette.codeBg
    ThemeToken.ACCENT -> palette.accent
    ThemeToken.SECOND -> palette.accentSoft
    ThemeToken.BACKGROUND -> palette.background
    else -> palette.background
}

@Composable
private fun GalleryHeader(title: String, hint: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Text(
            hint,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun PresetRow(
    title: String,
    presets: List<ColorPreset>,
    accent: Color,
    background: Color,
    onPick: (ColorPreset) -> Unit,
) {
    // One 2-column grid of live preview cards for plain and art presets alike,
    // like upstream's ThemeGrid: art worlds keep their painted preview plus the
    // landscape badge, plain themes show the same card on a flat background.
    Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(2).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                row.forEach { preset ->
                    val selected = preset.accent == accent && preset.background == background
                    ThemePreviewCard(
                        preset = preset,
                        selected = selected,
                        modifier = Modifier.weight(1f),
                        onPick = onPick
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * A small live preview, after upstream's ThemeCard: the theme's background (and its
 * painted world when it has one), a card with two text lines and a button shape, the
 * user's chat bubble, and three status dots. Every colour comes from [customPalette]
 * run on the preset's own three colours — no second colour model.
 */
@Composable
internal fun ThemePreviewCard(
    preset: ColorPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onPick: (ColorPreset) -> Unit,
) {
    val derived = remember(preset) { customPalette(preset.accent, preset.background, preset.second) }
    val text = derived.darkColors.onBackground
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                shape = shape
            )
            .clickable { onPick(preset) }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(84.dp)
                .background(preset.background)
                .artWallpaperPreview(preset)
                .padding(8.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(derived.surface)
                    .padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(0.8f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(text)
                )
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(derived.muted)
                )
                Box(
                    Modifier
                        .width(30.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(derived.accent)
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(34.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(derived.surfaceVariant)
            )
            Row(Modifier.align(Alignment.BottomStart), verticalAlignment = Alignment.CenterVertically) {
                listOf(derived.accent, derived.accentSoft, derived.muted).forEach { dot ->
                    Box(
                        Modifier
                            .padding(end = 3.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                }
            }
            if (preset.artId != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(16.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .border(1.dp, preset.background, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Landscape,
                        stringResource(R.string.appearance_art_badge),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                preset.label,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Filled.CheckCircle,
                    stringResource(R.string.appearance_gallery_in_use),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TokenRow(
    key: String,
    colour: Color,
    overridden: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: (Color) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onToggle() }) {
            Box(
                Modifier
                    .size(30.dp)
                    .background(colour, RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    key.replace('_', ' ').replaceFirstChar { it.uppercase() },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    ThemeToken.about(key),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            if (overridden) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.theme_reset), fontSize = 12.sp) }
            }
        }
        if (expanded) {
            ColorPicker(label = "", color = colour, onColorChange = onPick)
        }
    }
}

/** Says plainly when a hand-set colour makes text unreadable, instead of letting the user find out by squinting. */
@Composable
private fun ContrastNotes(palette: CustomPalette) {
    val body = contrastRatio(palette.darkColors.onSurface, palette.background)
    val muted = contrastRatio(palette.muted, palette.background)
    val onCard = contrastRatio(palette.darkColors.onSurface, palette.surface)
    val bodyNote = stringResource(R.string.theme_note_body_bg, "%.1f".format(body))
    val secondaryNote = stringResource(R.string.theme_note_secondary, "%.1f".format(muted))
    val cardNote = stringResource(R.string.theme_note_body_cards, "%.1f".format(onCard))
    val fineNote = stringResource(R.string.theme_readability_fine, "%.1f".format(body), "%.1f".format(muted))
    val problems = buildList {
        if (body < 4.5f) add(bodyNote)
        if (muted < 3.0f) add(secondaryNote)
        if (onCard < 4.5f) add(cardNote)
    }
    if (problems.isEmpty()) {
        Text(
            fineNote,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            problems.forEach { line ->
                Text(line, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
