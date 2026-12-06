package com.example.gemini.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Puts the theme's terminal colours into the terminal emulator: its shared colour scheme is what
 * every session starts from, and running sessions are reset to it so they repaint in the new
 * colours at once. [version] changes after each update, so terminal views know to redraw.
 *
 * Our palette holds eight tokens (not the upstream ~81), so the mapping is: foreground =
 * on-background, background = scheme background, cursor = accent; black/white/bright shades are
 * mixed from the theme, while the six chromatic ANSI colours stay fixed (there are no semantic
 * status colours in our palette to derive them from yet).
 */
object ThemeTerminal {
    @Volatile private var appliedKey: String? = null
    var version by mutableIntStateOf(0)
        private set

    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

    /** Repaints the terminal from the scheme in force ([Theme.kt] calls this on every theme bump). */
    fun apply(scheme: androidx.compose.material3.ColorScheme, accent: Color) {
        val key = "${scheme.background.toArgb()}/${scheme.onBackground.toArgb()}/${accent.toArgb()}"
        if (appliedKey == key) return
        appliedKey = key
        runCatching {
            val bg = scheme.background
            val fg = scheme.onBackground
            val p = java.util.Properties()
            p["foreground"] = hex(fg)
            p["background"] = hex(bg)
            p["cursor"] = hex(accent)
            val black = bg.mix(fg, 0.18f)
            val white = fg.mix(bg, 0.15f)
            val brightBlack = bg.mix(fg, 0.45f)
            val brightWhite = fg
            val red = Color(0xFFE06C75)
            val green = Color(0xFF98C379)
            val yellow = Color(0xFFE5C07B)
            val blue = Color(0xFF61AFEF)
            val magenta = Color(0xFFC678DD)
            val cyan = Color(0xFF56B6C2)
            val ansi = listOf(
                black, red, green, yellow, blue, magenta, cyan, white,
                brightBlack,
                red.mix(Color.White, 0.25f), green.mix(Color.White, 0.25f),
                yellow.mix(Color.White, 0.25f), blue.mix(Color.White, 0.25f),
                magenta.mix(Color.White, 0.25f), cyan.mix(Color.White, 0.25f),
                brightWhite,
            )
            ansi.forEachIndexed { i, v -> p["color$i"] = hex(v) }
            com.termux.terminal.TerminalColors.COLOR_SCHEME.updateWith(p)
            com.example.gemini.data.local.LocalTerminalManager.sessions.value.forEach { s ->
                runCatching { s.terminalSession.emulator?.mColors?.reset() }
            }
        }
        version++
    }
}
