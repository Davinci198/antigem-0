package com.example.gemini.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

/**
 * Draws the user's chat wallpaper behind the content of the element it is applied to (slice 1: picture only).
 * No-op when the mode is not PICTURE or no picture is loaded, so callers can always apply it.
 */
@Composable
fun Modifier.chatWallpaper(): Modifier {
    val mode = ChatWallpaper.mode
    val img = ChatWallpaper.userImage
    if (mode != ChatWallpaper.Mode.PICTURE || img == null) return this
    val bg = MaterialTheme.colorScheme.background
    val text = MaterialTheme.colorScheme.onBackground
    val least = ChatWallpaper.minFade(bg, text)
    val fade = max(ChatWallpaper.fade, least)
    val bitmap = if (ChatWallpaper.soften || img.sharp == null) img.soft else img.sharp!!
    return this.drawBehind {
        // image fills the element
        drawImage(
            image = bitmap,
            dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
            filterQuality = if (ChatWallpaper.soften) FilterQuality.Low else FilterQuality.Medium
        )
        // fade overlay for readability
        drawRect(color = bg.copy(alpha = fade))
    }
}