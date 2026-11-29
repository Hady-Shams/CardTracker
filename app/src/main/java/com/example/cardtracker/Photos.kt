package com.example.cardtracker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import java.io.File
import java.util.UUID

/** Photos attached to purchases and expenses. Stored small (max 1280 px, JPEG) in the app's own folder. */
object Photos {
    private fun dir(ctx: Context) = File(ctx.filesDir, "photos").also { it.mkdirs() }
    fun file(ctx: Context, name: String) = File(dir(ctx), name)

    /** Camera target: an empty file the camera app writes into (shared through the FileProvider). */
    fun tempFile(ctx: Context) = File(ctx.cacheDir, "camera_" + UUID.randomUUID() + ".jpg")

    fun importFrom(ctx: Context, uri: Uri): String? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > 2600) sample *= 2
        val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        if (raw == null) null else {
            val rot = ctx.contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
            } ?: 0f
            val scale = minOf(1f, 1280f / maxOf(raw.width, raw.height))
            val m = Matrix().apply { postScale(scale, scale); postRotate(rot) }
            val bmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            val name = UUID.randomUUID().toString() + ".jpg"
            file(ctx, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 75, it) }
            name
        }
    } catch (e: Exception) { null }

    fun load(ctx: Context, name: String): Bitmap? = file(ctx, name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun delete(ctx: Context, name: String?) { if (name != null) file(ctx, name).delete() }

    fun exportAll(ctx: Context, names: Collection<String>): Map<String, String> =
        names.distinct().mapNotNull { n -> file(ctx, n).takeIf { it.exists() }?.let { n to Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) } }.toMap()

    fun importAll(ctx: Context, map: Map<String, String>) {
        map.forEach { (n, b) -> if (!n.contains('/')) file(ctx, n).writeBytes(Base64.decode(b, Base64.DEFAULT)) }
    }
}
