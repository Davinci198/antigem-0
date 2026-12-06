package com.example.gemini.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * The colours the user chose, and whether they are used instead of the built-in palette.
 *
 * Kept in its own preferences file and mirrored in Compose snapshot state because the theme is read from every
 * composable: a change has to repaint the whole app without a restart.
 *
 * Three inputs (accent, background, second accent) drive the derivation in [customPalette]; [tokens] then lets any
 * single one of the eight [ThemeToken] colours be replaced outright, which is what the token editor and
 * `theme_mcp` write.
 */
object ThemePrefs {

    private const val FILE = "appearance"
    private const val KEY_ENABLED = "custom_colors"
    private const val KEY_ACCENT = "accent"
    private const val KEY_BACKGROUND = "background"
    private const val KEY_SECOND = "second_accent"
    private const val KEY_TOKENS = "token_"

    /** Settings → Appearance → App text size, in the same file so attachBaseContext reads one place. */
    const val APP_FONT_SCALE_KEY = "app_font_scale"
    const val APP_FONT_SCALE_DEFAULT = 1f

    /** Which half of the per-side gallery a stored colour belongs to. */
    const val SIDE_DARK = "dark"
    const val SIDE_LIGHT = "light"

    /** One-shot marker: the old single palette (KEY_ACCENT/…) was copied to both sides. */
    private const val KEY_V2 = "palette_v2"

    /** The app's own palette: warm amber on a near-black background. */
    val defaultAccent = Color(0xFFD97706)
    val defaultBackground = Color(0xFF181816)

    @Volatile
    private var prefs: SharedPreferences? = null

    /**
     * Compose snapshot state: reading it inside a composable makes that composable repaint when the colours change.
     * It is what lets the plain colour vals in Color.kt follow the theme.
     */
    val version = mutableStateOf(0L)

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
        ensureMigrated()
    }

    private fun store(): SharedPreferences? = prefs

    var enabled: Boolean
        get() = store()?.getBoolean(KEY_ENABLED, false) ?: false
        set(value) {
            store()?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
            bump()
        }

    // ------------------------------------------------------ per-side colour storage
    //
    // The gallery stores the light and dark palettes separately (`accent_dark`/`accent_light`,
    // …): a preset picked under "dark" only ever touches the dark side. The old single keys
    // (KEY_ACCENT/…) are only read by [ensureMigrated]; everything else goes through the side
    // helpers below. The legacy single-palette getters stay working and read the dark side, so
    // `theme_mcp` and old integrations keep the look they had.

    private fun keyFor(base: String, side: String) = "${base}_$side"

    private fun tokenKeyFor(key: String, side: String) = "token_${side}_$key"

    /** What a never-customised side falls back to: built-in defaults on dark, Porcelain on light. */
    private fun defaultTripleFor(side: String): Triple<Color, Color, Color?> =
        if (side == SIDE_LIGHT) {
            val light = lightPresets.firstOrNull()
            Triple(light?.accent ?: defaultAccent, light?.background ?: defaultBackground, light?.second)
        } else {
            Triple(defaultAccent, defaultBackground, null)
        }

    /**
     * One-shot migration, in `ThemePrefs` so no caller can forget it: when the single-palette
     * keys exist they are copied to BOTH sides (one palette derived both schemes, so the current
     * look is kept exactly); when nothing was ever stored, dark keeps the built-in defaults and
     * light starts Porcelain. Fresh [KEY_V2] then stops this from running again.
     */
    private fun ensureMigrated() {
        val p = store() ?: return
        if (p.contains(KEY_V2)) return
        val hasLegacy = p.contains(KEY_ENABLED) || p.contains(KEY_ACCENT) ||
            p.contains(KEY_BACKGROUND) || p.contains(KEY_SECOND) ||
            ThemeToken.keys.any { p.contains(KEY_TOKENS + it) }
        if (hasLegacy) {
            copyLegacyTo(SIDE_DARK)
            copyLegacyTo(SIDE_LIGHT)
            // Drop the single-palette keys: everything now reads the per-side keys, and leaving
            // them would let a future reader mistake them for the source of truth.
            val edit = p.edit()
            edit.remove(KEY_ACCENT).remove(KEY_BACKGROUND).remove(KEY_SECOND)
            ThemeToken.keys.forEach { edit.remove(KEY_TOKENS + it) }
            edit.apply()
        } else {
            val (da, db, ds) = defaultTripleFor(SIDE_DARK)
            val (la, lb, ls) = defaultTripleFor(SIDE_LIGHT)
            writeSide(SIDE_DARK, da, db, ds, emptyMap())
            writeSide(SIDE_LIGHT, la, lb, ls, emptyMap())
        }
        p.edit().putBoolean(KEY_V2, true).apply()
    }

    private fun copyLegacyTo(side: String) {
        val p = store() ?: return
        val accent = Color(p.getInt(KEY_ACCENT, defaultAccent.toArgb()))
        val background = Color(p.getInt(KEY_BACKGROUND, defaultBackground.toArgb()))
        val secondRaw = p.getInt(KEY_SECOND, Int.MIN_VALUE)
        val second = if (secondRaw == Int.MIN_VALUE) null else Color(secondRaw)
        val tokens = ThemeToken.keys.mapNotNull { key ->
            val stored = p.getInt(KEY_TOKENS + key, Int.MIN_VALUE)
            if (stored == Int.MIN_VALUE) null else key to Color(stored)
        }.toMap()
        writeSide(side, accent, background, second, tokens)
    }

    private fun writeSide(
        side: String,
        accent: Color,
        background: Color,
        secondAccent: Color?,
        tokens: Map<String, Color>,
    ) {
        val edit = store()?.edit() ?: return
        edit.putInt(keyFor(KEY_ACCENT, side), accent.toArgb())
        edit.putInt(keyFor(KEY_BACKGROUND, side), background.toArgb())
        if (secondAccent == null) edit.remove(keyFor(KEY_SECOND, side))
        else edit.putInt(keyFor(KEY_SECOND, side), secondAccent.toArgb())
        ThemeToken.keys.forEach { key ->
            val color = tokens[key]
            if (color == null) edit.remove(tokenKeyFor(key, side))
            else edit.putInt(tokenKeyFor(key, side), color.toArgb())
        }
        edit.apply()
    }

    fun accentFor(side: String): Color {
        ensureMigrated()
        val fallback = defaultTripleFor(side).first
        return Color(store()?.getInt(keyFor(KEY_ACCENT, side), fallback.toArgb()) ?: fallback.toArgb())
    }

    fun backgroundFor(side: String): Color {
        ensureMigrated()
        val fallback = defaultTripleFor(side).second
        return Color(store()?.getInt(keyFor(KEY_BACKGROUND, side), fallback.toArgb()) ?: fallback.toArgb())
    }

    /** The second colour the side set, or null when it should follow the accent (rotated by 30°). */
    fun secondFor(side: String): Color? {
        ensureMigrated()
        return store()?.let { p ->
            val stored = p.getInt(keyFor(KEY_SECOND, side), Int.MIN_VALUE)
            if (stored == Int.MIN_VALUE) null else Color(stored)
        }
    }

    /** Token → colour for one side, only the tokens that were set by hand. */
    fun tokensFor(side: String): Map<String, Color> {
        ensureMigrated()
        val p = store() ?: return emptyMap()
        return ThemeToken.keys.mapNotNull { key ->
            val stored = p.getInt(tokenKeyFor(key, side), Int.MIN_VALUE)
            if (stored == Int.MIN_VALUE) null else key to Color(stored)
        }.toMap()
    }

    fun tokenFor(side: String, key: String): Color? {
        ensureMigrated()
        return store()?.let { p ->
            val stored = p.getInt(tokenKeyFor(key, side), Int.MIN_VALUE)
            if (stored == Int.MIN_VALUE) null else Color(stored)
        }
    }

    /** The palette one side's stored colours produce — what the gallery previews. */
    fun paletteForSide(side: String): CustomPalette =
        customPalette(accentFor(side), backgroundFor(side), secondFor(side), tokensFor(side))

    /** Writes one side only and enables custom colours; the other side is untouched. */
    fun setThemeForSide(
        side: String,
        accent: Color,
        background: Color,
        secondAccent: Color?,
        tokens: Map<String, Color>,
    ) {
        ensureMigrated()
        writeSide(side, accent, background, secondAccent, tokens)
        store()?.edit()?.putBoolean(KEY_ENABLED, true)?.apply()
        bump()
    }

    /** Sets one token on one side outright; a null colour drops the override. */
    fun setTokenForSide(side: String, key: String, color: Color?) {
        ensureMigrated()
        val edit = store()?.edit() ?: return
        if (color == null) edit.remove(tokenKeyFor(key, side))
        else edit.putInt(tokenKeyFor(key, side), color.toArgb())
        edit.putBoolean(KEY_ENABLED, true).apply()
        bump()
    }

    // ------------------------------------------------------ legacy single-palette API
    // Kept working: reads see the dark side, writes go to both sides (the old global behaviour).

    val accent: Color
        get() = accentFor(SIDE_DARK)

    val background: Color
        get() = backgroundFor(SIDE_DARK)

    /** The second colour the user set, or null when it should follow the accent (rotated by 30°). */
    val secondAccent: Color?
        get() = secondFor(SIDE_DARK)

    /** Token → colour, only for the tokens that were set by hand. */
    fun tokens(): Map<String, Color> = tokensFor(SIDE_DARK)

    fun token(key: String): Color? = tokenFor(SIDE_DARK, key)

    /** Sets one token outright on both sides; a null colour drops the override and lets it be derived again. */
    fun setToken(key: String, color: Color?) {
        ensureMigrated()
        listOf(SIDE_DARK, SIDE_LIGHT).forEach { side ->
            val edit = store()?.edit() ?: return@forEach
            if (color == null) edit.remove(tokenKeyFor(key, side))
            else edit.putInt(tokenKeyFor(key, side), color.toArgb())
            edit.apply()
        }
        store()?.edit()?.putBoolean(KEY_ENABLED, true)?.apply()
        bump()
    }

    fun setColors(accent: Color, background: Color, secondAccent: Color? = null) {
        ensureMigrated()
        listOf(SIDE_DARK, SIDE_LIGHT).forEach { side ->
            writeSide(side, accent, background, secondAccent, tokensFor(side))
        }
        store()?.edit()?.putBoolean(KEY_ENABLED, true)?.apply()
        bump()
    }

    /** Everything at once, as `theme_mcp` (and the token editor) needs it: goes to both sides. */
    fun setTheme(accent: Color, background: Color, secondAccent: Color?, tokens: Map<String, Color>) {
        ensureMigrated()
        listOf(SIDE_DARK, SIDE_LIGHT).forEach { side ->
            writeSide(side, accent, background, secondAccent, tokens)
        }
        store()?.edit()?.putBoolean(KEY_ENABLED, true)?.apply()
        bump()
    }

    /** One of the shipped themes, applied in full — to its own side only, the other side keeps its look. */
    fun applyPreset(preset: ColorPreset) {
        setThemeForSide(
            if (preset.dark) SIDE_DARK else SIDE_LIGHT,
            preset.accent, preset.background, preset.second, emptyMap(),
        )
    }

    /** Back to the app's own palette. */
    fun reset() {
        val edit = store()?.edit()
            ?.remove(KEY_ACCENT)
            ?.remove(KEY_BACKGROUND)
            ?.remove(KEY_SECOND)
            ?.putBoolean(KEY_ENABLED, false)
        ThemeToken.keys.forEach { edit?.remove(KEY_TOKENS + it) }
        listOf(SIDE_DARK, SIDE_LIGHT).forEach { side ->
            edit?.remove(keyFor(KEY_ACCENT, side))
            edit?.remove(keyFor(KEY_BACKGROUND, side))
            edit?.remove(keyFor(KEY_SECOND, side))
            ThemeToken.keys.forEach { edit?.remove(tokenKeyFor(it, side)) }
        }
        edit?.apply()
        bump()
    }

    /**
     * The palette currently in force; null while the built-in theme should be used. The dark
     * scheme comes from the dark side's stored colours, the light scheme from the light side's.
     */
    fun palette(): CustomPalette? {
        if (!enabled) return null
        ensureMigrated()
        val dark = customPalette(accentFor(SIDE_DARK), backgroundFor(SIDE_DARK), secondFor(SIDE_DARK), tokensFor(SIDE_DARK))
        val light = customPalette(accentFor(SIDE_LIGHT), backgroundFor(SIDE_LIGHT), secondFor(SIDE_LIGHT), tokensFor(SIDE_LIGHT))
        return dark.copy(lightColors = light.lightColors)
    }

    /** The palette these colours would produce, whether or not they are in force — what the editor previews. */
    fun previewPalette(
        accent: Color,
        background: Color,
        secondAccent: Color?,
        tokens: Map<String, Color>,
    ): CustomPalette = customPalette(accent, background, secondAccent, tokens)

    // ------------------------------------------------------ app text size

    var appFontScale: Float
        get() = (store()?.getFloat(APP_FONT_SCALE_KEY, APP_FONT_SCALE_DEFAULT)
            ?: APP_FONT_SCALE_DEFAULT).coerceIn(AppFontScale.MIN, AppFontScale.MAX)
        set(value) {
            store()?.edit()?.putFloat(APP_FONT_SCALE_KEY, value.coerceIn(AppFontScale.MIN, AppFontScale.MAX))?.apply()
            bump()
        }

    /** attachBaseContext runs before [init], so this reads the file without the singleton. */
    fun readAppFontScale(context: Context): Float =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getFloat(APP_FONT_SCALE_KEY, APP_FONT_SCALE_DEFAULT)
            .coerceIn(AppFontScale.MIN, AppFontScale.MAX)

    private fun bump() {
        version.value = System.currentTimeMillis()
    }
}
