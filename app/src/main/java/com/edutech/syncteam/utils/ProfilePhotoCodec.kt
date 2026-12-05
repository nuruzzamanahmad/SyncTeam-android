package com.edutech.syncteam.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.content.res.Resources
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Mengubah foto dari galeri menjadi string Base64 kecil untuk disimpan di Firestore,
 * dan sebaliknya (decode ke Bitmap untuk ditampilkan).
 *
 * Alur encode: baca gambar (hemat memori) -> koreksi rotasi EXIF -> center-crop persegi
 * -> ubah ukuran maks. 200x200 px -> kompres JPEG kualitas 70% -> Base64.
 */
object ProfilePhotoCodec {

    const val MAX_SIZE_PX = 200
    const val JPEG_QUALITY = 70

    /** Mengembalikan Base64 (tanpa baris baru) atau null bila gambar gagal dibaca. */
    suspend fun encodeFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val source = decodeSampled(context, uri) ?: return@runCatching null
            val rotated = applyExifRotation(context, uri, source)
            val square = centerCropAndResize(rotated)

            val out = ByteArrayOutputStream()
            square.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /** Decode Base64 menjadi Bitmap; null jika kosong atau rusak. */
    fun decodeToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    /** Drawable berbentuk lingkaran dari Base64, atau null bila tidak ada foto valid. */
    fun decodeToCircularDrawable(resources: Resources, base64: String?): Drawable? {
        val bitmap = decodeToBitmap(base64) ?: return null
        return RoundedBitmapDrawableFactory.create(resources, bitmap).apply { isCircular = true }
    }

    private fun decodeSampled(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Ambil sampel ~2x ukuran target agar hasil resize tetap tajam namun hemat memori.
        val shortSide = minOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (shortSide / (sample * 2) >= MAX_SIZE_PX * 2) sample *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun applyExifRotation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** Center-crop menjadi persegi lalu skala ke maks. 200x200 (tanpa upscaling). */
    private fun centerCropAndResize(src: Bitmap): Bitmap {
        val side = minOf(src.width, src.height)
        val left = (src.width - side) / 2
        val top = (src.height - side) / 2
        val target = minOf(side, MAX_SIZE_PX)

        val result = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE) // JPEG tidak mendukung transparansi
        canvas.drawBitmap(
            src,
            Rect(left, top, left + side, top + side),
            Rect(0, 0, target, target),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        )
        return result
    }
}
