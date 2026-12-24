package com.deutschklinik.app.feature.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** A teacher's or school's picture, ready to upload. */
@Serializable
class Logo(private val base64: String, val type: String) {
    val bytes: ByteArray get() = Base64.decode(base64, Base64.NO_WRAP)
    val extension get() = when (type) { "image/webp" -> "webp"; "image/jpeg" -> "jpg"; else -> "png" }

    companion object {
        private const val CANVAS = 320; private const val BOX = 288f

        /** `shrinkLogo` (`konto.js`): the whole picture, never cropped, centred on a transparent 320 × 320 canvas. */
        suspend fun from(context: Context, uri: Uri): Logo = withContext(Dispatchers.IO) {
            val unreadable = Message("This picture cannot be read.", "Dieses Bild kann nicht gelesen werden.")
            val data = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null } ?: throw unreadable
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(data, 0, data.size, it) }
            if (size.outWidth <= 0 || size.outHeight <= 0) throw unreadable
            var step = 1; while (maxOf(size.outWidth, size.outHeight) / (step * 2) >= BOX * 2) step *= 2
            val raw = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = step }) ?: throw unreadable
            val turn = when (try { ExifInterface(ByteArrayInputStream(data)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (_: Exception) { 1 }) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
            val picture = if (turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
            val s = minOf(1f, BOX / maxOf(picture.width, picture.height)); val w = picture.width * s; val h = picture.height * s
            val out = Bitmap.createBitmap(CANVAS, CANVAS, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(picture, null, RectF((CANVAS - w) / 2, (CANVAS - h) / 2, (CANVAS + w) / 2, (CANVAS + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            @Suppress("DEPRECATION") val webp = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            fun pack(b: Bitmap, f: Bitmap.CompressFormat, type: String) = Logo(Base64.encodeToString(ByteArrayOutputStream().also { b.compress(f, 90, it) }.toByteArray(), Base64.NO_WRAP), type)
            val small = pack(out, webp, "image/webp")
            if (small.base64.length < 390_000) return@withContext small
            val flat = Bitmap.createBitmap(CANVAS, CANVAS, Bitmap.Config.ARGB_8888); Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(out, 0f, 0f, null) }
            pack(flat, Bitmap.CompressFormat.JPEG, "image/jpeg")
        }
    }
}

@Serializable
class PendingLogo(val email: String, val logo: Logo)
