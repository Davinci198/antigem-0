package com.example.gemini.ui.components

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A screen kept alive while another is shown (alpha 0, moved off-screen): while [visible] is false TalkBack
 * can't reach it and keyboard focus doesn't walk into it. Put it LAST in the modifier chain.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.hiddenWhileOffscreen(visible: Boolean): Modifier =
    this
        .focusProperties {
            onEnter = {
                if (!visible && requestedFocusDirection != FocusDirection.Enter) cancelFocusChange()
            }
        }
        .focusGroup()
        .then(if (visible) Modifier else Modifier.clearAndSetSemantics { })

/** TalkBack reads a label + description + Switch row as one item and double-tap toggles it. */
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

/** The Switch inside a [toggleRowSemantics] row stays tappable but is not a second TalkBack stop. */
fun Modifier.mergedIntoRow(): Modifier = clearAndSetSemantics { }

/** True while TalkBack (touch exploration) is on; updates while the app is showing. */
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

/**
 * At least 48 x 48dp, for everyone, not only while TalkBack is on. 48dp is the Material minimum
 * touch target: a smaller target is hard to hit for anyone, and gating it on TalkBack left every
 * other user with the small target too. [talkBackOn] is kept so existing call sites still compile;
 * it no longer gates anything. [minSize] compensates a scaled LocalDensity (the switcher size).
 * Put this LAST in the modifier chain: a later `.size()` / `.height()` would shrink the target again.
 */
fun Modifier.a11yMinTouchTarget(talkBackOn: Boolean = true, minSize: Dp = 48.dp): Modifier =
    this.sizeIn(minWidth = minSize, minHeight = minSize)

/** True while a full-screen layer (the page overview) covers all pages. MainActivity provides it. */
val LocalCoveredForTalkBack = compositionLocalOf { false }

/** Native Views (terminal, editor, WebView) leave TalkBack while hidden or covered by the page overview. */
@Composable
fun HideFromTalkBackWhile(view: android.view.View?, hidden: Boolean) {
    val hide = hidden || LocalCoveredForTalkBack.current
    DisposableEffect(view, hide) {
        view?.importantForAccessibility =
            if (hide) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        onDispose { }
    }
}
