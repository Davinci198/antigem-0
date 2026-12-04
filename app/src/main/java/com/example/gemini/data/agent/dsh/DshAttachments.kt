package com.example.gemini.data.agent.dsh

import android.content.Context
import android.graphics.BitmapFactory
import com.example.gemini.data.local.LocalEnvironmentManager
import java.io.File
import java.security.MessageDigest

/**
 * Stores an image where the harness can read it, and returns the reference its protocol wants.
 *
 * DSH keeps attachments as immutable content-addressed objects under
 * `$DSH_HOME/attachments/v1/objects/<first two hex>/<sha256>`, and a message refers to one by
 * `sha256:<hex>` plus media type, byte count and pixel size. The harness's own admission path
 * re-encodes images; writing the file directly is the same contract on the read side, which is what
 * matters for a message the app sends.
 */
object DshAttachments {

    private val ALLOWED = setOf("image/png", "image/jpeg", "image/webp", "image/gif")

    data class Stored(
        val id: String,
        val mediaType: String,
        val bytes: Long,
        val width: Int,
        val height: Int,
        val name: String,
    )

    fun store(
        context: Context,
        data: ByteArray,
        mediaType: String,
        name: String,
    ): Stored? {
        if (data.isEmpty() || mediaType !in ALLOWED) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sha = MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it) }
        val root = File(LocalEnvironmentManager.getUbuntuRootDir(context), DshGuestPaths.DSH_HOME.trimStart('/'))
        val objectFile = File(root, "attachments/v1/objects/${sha.take(2)}/$sha")
        if (!objectFile.isFile) {
            objectFile.parentFile?.mkdirs()
            objectFile.writeBytes(data)
        }
        return Stored("sha256:$sha", mediaType, data.size.toLong(), bounds.outWidth, bounds.outHeight, name)
    }
}
