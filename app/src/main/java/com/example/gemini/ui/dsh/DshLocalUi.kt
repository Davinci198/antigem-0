package com.example.gemini.ui.dsh

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.ui.settings.SettingsSection

// ---- accessibility helpers the upstream pages use (the fork has no DSH-owned copy of them) ----

/** True while TalkBack (touch exploration) is on; updates when it is switched on or off while the screen is showing. */
@Composable
fun rememberTalkBackOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled -> on = enabled }
        manager?.addTouchExplorationStateChangeListener(listener)
        on = manager?.isTouchExplorationEnabled == true
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** [rememberTalkBackOn] read once at the root of the DSH settings, for rows that need it. */
val LocalTalkBackOn = compositionLocalOf { false }

/**
 * At least 48 × 48dp, for everyone, not only while TalkBack is on — 48dp is the Material minimum
 * touch target. [talkBackOn] is kept so existing call sites still compile; it no longer gates
 * anything. Put this LAST in the modifier chain: a later `.size()` would shrink the target again
 * (that is how the DSH model rows ended up with 32dp edit/delete buttons).
 */
fun Modifier.a11yMinTouchTarget(talkBackOn: Boolean = true, minSize: Dp = 48.dp): Modifier =
    this.sizeIn(minWidth = minSize, minHeight = minSize)

/** On a row that toggles something: TalkBack reads it as one switch, not as a row plus a switch. */
fun Modifier.toggleRowSemantics(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    role: Role = Role.Switch,
    enabled: Boolean = true
): Modifier = semantics(mergeDescendants = true) {
    this.role = role
    toggleableState = ToggleableState(checked)
    if (!enabled || onCheckedChange == null) disabled()
    if (onCheckedChange != null) onClick { if (enabled) onCheckedChange(!checked); enabled }
}

/** On the Switch / Checkbox inside a row that has [toggleRowSemantics]: hidden from TalkBack, still works by touch. */
fun Modifier.mergedIntoRow(): Modifier = clearAndSetSemantics { }

/** A small grey line of explanation, as the upstream DSH pages draw it. */
@Composable
fun DshMuted(text: String, modifier: Modifier = Modifier) =
    Text(
        text, fontSize = 12.sp, lineHeight = 16.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = modifier
    )

// ---- settings search ----

/**
 * The upstream pages mark rows for the settings search. The fork's search index is a shared file this port may not
 * touch, so the marker is a no-op here: the row is unchanged and the page still works.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.searchableSetting(
    section: SettingsSection,
    title: String,
    hint: String? = null,
    keywords: String? = null,
    page: String? = null,
    jarvis: String? = null,
): Modifier = this

/** [content] (a row that takes no modifier), kept as a composable scope like upstream's search wrapper. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun SearchableSetting(
    section: SettingsSection,
    title: String,
    hint: String? = null,
    keywords: String? = null,
    page: String? = null,
    jarvis: String? = null,
    content: @Composable () -> Unit,
) {
    content()
}

// ---- model picker's provider filter (upstream ai.antigem.ui.models.ProviderFilterRow) ----

/** One chip of [ProviderFilterRow]: [key] is what the picker saves, [hasCurrent] marks the chip holding the chat's model. */
data class ProviderChip(val key: String, val label: String, val count: Int, val hasCurrent: Boolean = false)

/**
 * The model pickers' provider filter: "All" and one chip per provider, scrolling sideways, so one provider's models
 * are a tap away however many providers are set up. A dot marks the chip that holds the chat's current model.
 */
@Composable
fun ProviderFilterRow(chips: List<ProviderChip>, selected: String, accent: Color, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val i = chips.indexOfFirst { it.key == selected }
        if (i > 1) listState.scrollToItem(i - 1)
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(chips, key = { it.key }) { chip ->
            val on = chip.key == selected
            Surface(
                shape = RoundedCornerShape(50),
                color = if (on) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (on) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                modifier = Modifier.clip(RoundedCornerShape(50)).selectable(selected = on, role = Role.Tab) { onSelect(chip.key) }
            ) {
                val spoken = "${chip.label}, ${chip.count} models" + if (chip.hasCurrent) ", has the chat's model" else ""
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp).clearAndSetSemantics { contentDescription = spoken },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (chip.hasCurrent) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        chip.label,
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(chip.count.toString(), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                }
            }
        }
    }
}
