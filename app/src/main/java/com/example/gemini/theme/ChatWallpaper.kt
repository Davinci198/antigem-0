package com.example.gemini.theme

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.Matrix

/**
 * Chat wallpaper: a picture drawn behind the chat messages. Slice 1 ports only the user's own picture
 * (Mode PICTURE); theme art, per-chat overrides, terminal/sidebar wallpapers are out of scope.
 *
 * Prefs live in their own file ("wallpaper") so wallpaper state (mode, fade, soften, image) stays independent
 * of the colour palette in ThemePrefs ("appearance") and can be reset without touching colours.
 */
object ChatWallpaper {
    enum class Mode { THEME, NONE, PICTURE }

    private const val KEY_MODE = "chat_wallpaper_mode"
    private const val KEY_FADE = "chat_wallpaper_fade"
    private const val KEY_BLUR = "chat_wallpaper_blur"
    private const val FILE = "chat_wallpaper.jpg"
    private const val SOFT_DIVISOR = 12
    private const val TARGET_CONTRAST = 7f
    private const val SRC_MAX = 1280

    private var sp: SharedPreferences? = null
    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var mode by mutableStateOf(Mode.THEME)
        private set
    var fade by mutableFloatStateOf(0.55f)
        private set
    var soften by mutableStateOf(true)
        private set
    var userImage by mutableStateOf<WallpaperImage?>(null)
        private set

    fun init(context: Context) {
        if (sp != null) return
        val app = context.applicationContext
        val p = app.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
        sp = p
        appContext = app
        mode = runCatching { Mode.valueOf(p.getString(KEY_MODE, Mode.THEME.name)!!) }.getOrDefault(Mode.THEME)
        fade = p.getFloat(KEY_FADE, 0.55f).coerceIn(0f, 0.95f)
        soften = p.getBoolean(KEY_BLUR, true)
        if (mode == Mode.PICTURE) scope.launch { loadUser() }
    }

    private fun userFile(): File? = appContext?.filesDir?.let { File(it, FILE) }

    private suspend fun readImage(f: File, keepSharp: Boolean): WallpaperImage? = withContext(Dispatchers.Default) {
        try {
            if (!f.isFile) return@withContext null
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return@withContext null
            val w = (bmp.width / SOFT_DIVISOR).coerceAtLeast(8)
            val h = (bmp.height / SOFT_DIVISOR).coerceAtLeast(8)
            val half = Bitmap.createScaledBitmap(bmp, (bmp.width / 3).coerceAtLeast(w), (bmp.height / 3).coerceAtLeast(h), true)
            val small = Bitmap.createScaledBitmap(half, w, h, true)
            if (half !== bmp && half !== small) half.recycle()
            val avg = averageOf(small)
            val sharp = if (keepSharp) bmp.asImageBitmap() else {
                if (bmp !== small) bmp.recycle()
                null
            }
            WallpaperImage(sharp, small.asImageBitmap(), avg)
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadUser() {
        val f = userFile() ?: return
        val img = readImage(f, keepSharp = !soften)
        if (img == null) {
            if (mode == Mode.PICTURE) select(Mode.THEME)
            return
        }
        userImage = img
    }

    private fun averageOf(b: Bitmap): Color {
        var r = 0L; var g = 0L; var bl = 0L
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (c in px) {
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            bl += c and 0xFF
        }
        val n = px.size.coerceAtLeast(1)
        return Color((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }

    private suspend fun decodeSource(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val cr = context.applicationContext.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            (cr.openInputStream(uri) ?: return@withContext null).use { BitmapFactory.decodeStream(it, null, bounds) }
            val w = bounds.outWidth; val h = bounds.outHeight
            if (w <= 0 || h <= 0) return@withContext null
            var sample = 1
            while (maxOf(w, h) / (sample * 2) >= SRC_MAX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@withContext null
            val degrees = try {
                cr.openInputStream(uri)?.use {
                    when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0)) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                } ?: 0
            } catch (_: Throwable) { 0 }
            val longest = maxOf(bmp.width, bmp.height)
            val scale = if (longest > SRC_MAX) SRC_MAX.toFloat() / longest else 1f
            if (degrees != 0 || scale < 1f) {
                val m = Matrix().apply { postScale(scale, scale); postRotate(degrees.toFloat()) }
                val turned = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (turned !== bmp) bmp.recycle()
                bmp = turned
            }
            bmp
        } catch (_: Throwable) { null }
    }

    private suspend fun saveFrom(context: Context, uri: Uri, target: File): Boolean {
        val bmp = decodeSource(context, uri) ?: return false
        return withContext(Dispatchers.IO) {
            try {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, target.name + ".tmp")
                tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                tmp.renameTo(target) || run { target.delete(); tmp.renameTo(target) }
            } catch (_: Throwable) { false }
            finally { bmp.recycle() }
        }
    }

    suspend fun setPicture(context: Context, uri: Uri): Boolean {
        val f = userFile() ?: return false
        if (!saveFrom(context, uri, f)) return false
        val img = readImage(f, keepSharp = !soften) ?: return false
        userImage = img
        select(Mode.PICTURE)
        return true
    }

    fun select(m: Mode) {
        mode = m
        sp?.edit()?.putString(KEY_MODE, m.name)?.apply()
        if (m == Mode.PICTURE && userImage == null) scope.launch { loadUser() }
    }

    fun changeFade(f: Float) {
        fade = f.coerceIn(0f, 0.95f)
        sp?.edit()?.putFloat(KEY_FADE, fade)?.apply()
    }

    fun changeSoften(on: Boolean) {
        soften = on
        sp?.edit()?.putBoolean(KEY_BLUR, on)?.apply()
        if (userImage != null) scope.launch { userFile()?.let { f -> readImage(f, keepSharp = !on)?.let { userImage = it } } }
    }

    val pictureReady: Boolean get() = userImage != null

    fun minFade(image: WallpaperImage?, bg: Color, text: Color, wanted: Float = TARGET_CONTRAST): Float {
        val avg = image?.average ?: return 0.6f
        val target = if (soften) wanted else wanted + 1.5f
        var a = 0f
        while (a < 0.95f) {
            if (contrast(text, bg.copy(alpha = a).compositeOver(avg)) >= target) return a
            a += 0.05f
        }
        return 0.95f
    }

    fun minFade(bg: Color, text: Color): Float = minFade(userImage, bg, text)

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
}

class WallpaperImage(val sharp: ImageBitmap?, val soft: ImageBitmap, val average: Color)